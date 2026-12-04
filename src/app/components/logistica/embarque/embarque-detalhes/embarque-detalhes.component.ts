import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { LOGISTICS_SERVICE } from '../../../../services/logistics/logistics-service.token';
import { embarqueErrorMessage } from '../../../../services/logistics/logistics-http.service';
import { HasPermissionDirective } from '../../../../directives/has-permission.directive';
import { isoToBrText, parseIsoDate } from '../../../../shared/date/date-utils';
import { Embarque, ShipmentStatus, TrackingStatus } from '../../../../../types/embarque';
import { STATUS_EMBARQUE_LABEL, STATUS_TRACKING_LABEL, formatMoney } from '../embarque-form/embarque-form.model';

@Component({
  selector: 'app-embarque-detalhes',
  standalone: true,
  imports: [CommonModule, MatButtonModule, MatIconModule, MatTooltipModule, MatSnackBarModule, HasPermissionDirective],
  templateUrl: './embarque-detalhes.component.html',
  styleUrls: ['./embarque-detalhes.component.scss']
})
export class EmbarqueDetalhesComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly service = inject(LOGISTICS_SERVICE);
  private readonly snackBar = inject(MatSnackBar);

  embarque: Embarque | null = null;
  loading = true;
  erro = '';
  embarqueId: string | null = null;

  ngOnInit(): void {
    this.embarqueId = this.route.snapshot.paramMap.get('id');
    if (this.embarqueId) {
      this.loadEmbarque(this.embarqueId);
    } else {
      this.goBack();
    }
  }

  loadEmbarque(id: string): void {
    this.loading = true;
    this.erro = '';
    this.service.getEmbarqueById(id).subscribe({
      next: (e) => { this.embarque = e; this.loading = false; },
      error: (err) => {
        this.erro = embarqueErrorMessage(err);
        this.loading = false;
        this.snackBar.open(this.erro, 'Fechar', { duration: 5000 });
      }
    });
  }

  refreshData(): void {
    if (this.embarqueId) this.loadEmbarque(this.embarqueId);
  }

  editEmbarque(): void {
    if (this.embarque) this.router.navigate(['/home-logged/logistica/embarque/editar', this.embarque.id]);
  }

  goBack(): void {
    this.router.navigate(['/home-logged/logistica/embarque']);
  }

  openTracking(): void {
    const url = this.embarque?.trackingUrl;
    if (url && /^https:\/\//i.test(url)) window.open(url, '_blank', 'noopener');
  }

  statusLabel(s: ShipmentStatus): string { return STATUS_EMBARQUE_LABEL[s] ?? s; }
  trackingLabel(s: TrackingStatus): string { return STATUS_TRACKING_LABEL[s] ?? s; }

  getStatusBadgeClass(status: ShipmentStatus): string {
    switch (status) {
      case 'PLANEJADO': return 'badge-secondary';
      case 'EM_TRANSITO': return 'badge-primary';
      case 'ENTREGUE': return 'badge-success';
      case 'CANCELADO': return 'badge-danger';
      default: return 'badge-secondary';
    }
  }

  getTrackingStatusBadgeClass(status: TrackingStatus): string {
    switch (status) {
      case 'On Time': return 'badge-success';
      case 'Delayed': return 'badge-danger';
      case 'Risk': return 'badge-warning';
      default: return 'badge-secondary';
    }
  }

  getRiskScoreClass(score?: number): string {
    if (score == null) return 'text-muted';
    if (score < 20) return 'text-success';
    if (score < 50) return 'text-warning';
    return 'text-danger';
  }

  money(value?: number | null): string {
    return value == null ? 'Sem dados' : formatMoney(value, this.embarque?.financeiro?.currency ?? 'BRL');
  }

  date(iso?: string | null): string { return isoToBrText(iso) || 'Sem dados'; }

  formatQuantity(quantity: number, unit: string): string {
    return `${quantity.toLocaleString('pt-BR')} ${unit}`;
  }

  calculateProgress(): number {
    switch (this.embarque?.shipmentStatus) {
      case 'PLANEJADO': return 20;
      case 'EM_TRANSITO': return 70;
      case 'ENTREGUE': return 100;
      default: return 0;
    }
  }

  getProgressBarClass(): string {
    const p = this.calculateProgress();
    if (p >= 100) return 'bg-success';
    if (p >= 70) return 'bg-info';
    return 'bg-primary';
  }

  /** Dias entre hoje e o ETA (negativo quando já passou); null sem ETA. */
  getDaysToArrival(): number | null {
    const eta = parseIsoDate(this.embarque?.eta);
    if (!eta) return null;
    const hoje = new Date();
    hoje.setHours(0, 0, 0, 0);
    return Math.round((eta.getTime() - hoje.getTime()) / 86_400_000);
  }
}
