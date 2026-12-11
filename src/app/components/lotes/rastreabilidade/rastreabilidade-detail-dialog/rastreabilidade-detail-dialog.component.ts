import { Component, Inject, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatExpansionModule } from '@angular/material/expansion';
import { RastreabilidadeHttpService } from '../../../../services/lotes/rastreabilidade-http.service';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import { aplicarErrosCampos } from '../../../../services/http-erro';
import { MatTabsModule } from '@angular/material/tabs';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatTableModule } from '@angular/material/table';
import { MatListModule } from '@angular/material/list';
import { MatChipsModule } from '@angular/material/chips';
import { MatDividerModule } from '@angular/material/divider';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  RastreabilidadeLote,
  TimelineEvent,
  TimelineEventType,
  TraceDocument,
  AITraceInsights,
  RiskLevel,
  SupplyChainNode
} from '../../../../../types/rastreabilidade';

export interface RastreabilidadeDetailData {
  lote: RastreabilidadeLote;
  timeline: TimelineEvent[];
  documents: TraceDocument[];
  aiInsights: AITraceInsights | null;
  supplyChainNodes: SupplyChainNode[];
}

@Component({
  selector: 'app-rastreabilidade-detail-dialog',
  standalone: true,
  imports: [
    CommonModule,
    MatDialogModule,
    MatTabsModule,
    MatIconModule,
    MatButtonModule,
    MatTableModule,
    MatListModule,
    MatChipsModule,
    MatDividerModule,
    MatTooltipModule,
    ReactiveFormsModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatDatepickerModule,
    MatSnackBarModule,
    MatExpansionModule
  ],
  providers: [...PT_BR_DATE_PROVIDERS],
  templateUrl: './rastreabilidade-detail-dialog.component.html',
  styleUrls: ['./rastreabilidade-detail-dialog.component.scss']
})
export class RastreabilidadeDetailDialogComponent {

  docDisplayedColumns = ['documentType', 'documentNumber', 'issueDate', 'status'];

  private readonly service = inject(RastreabilidadeHttpService);
  private readonly fb = inject(FormBuilder);
  private readonly snackBar = inject(MatSnackBar);
  /** true quando uma etapa foi registrada (a lista é recarregada ao fechar). */
  alterou = false;
  salvandoEtapa = false;

  /** Etapas de campo e de entrega registradas manualmente (as demais vêm dos documentos e embarques). */
  readonly etapasManuais: { tipo: TimelineEventType; nome: string }[] = [
    { tipo: 'SAFRA', nome: 'Safra / plantio' },
    { tipo: 'FAZENDA', nome: 'Manejo na fazenda' },
    { tipo: 'COLHEITA', nome: 'Colheita' },
    { tipo: 'RECEBIMENTO', nome: 'Recebimento' },
    { tipo: 'CLIENTE', nome: 'Entrega ao cliente' }
  ];

  readonly etapaForm = this.fb.group({
    eventType: ['' as TimelineEventType | '', Validators.required],
    title: [''],
    date: [new Date() as Date | null, Validators.required],
    location: [''],
    responsibleUser: [''],
    description: [''],
    observations: ['']
  });

  constructor(@Inject(MAT_DIALOG_DATA) public data: RastreabilidadeDetailData) {
  }

  registrarEtapa(): void {
    if (this.etapaForm.invalid) {
      this.etapaForm.markAllAsTouched();
      return;
    }
    const v = this.etapaForm.getRawValue();
    this.salvandoEtapa = true;
    this.service
      .registrarEvento(this.data.lote.id, {
        eventType: v.eventType as TimelineEventType,
        title: v.title || '',
        description: v.description || null,
        date: new Date(v.date as Date).toISOString(),
        location: v.location || null,
        responsibleUser: v.responsibleUser || null,
        observations: v.observations || null
      })
      .subscribe({
        next: () => {
          this.alterou = true;
          this.etapaForm.reset({ date: new Date() });
          this.service.getTimeline(this.data.lote.id).subscribe((t) => (this.data.timeline = t));
          this.service.getSupplyChainNodes(this.data.lote.id).subscribe((n) => (this.data.supplyChainNodes = n));
          this.service.getAIInsights(this.data.lote.id).subscribe((i) => (this.data.aiInsights = i));
          this.salvandoEtapa = false;
          this.snackBar.open('Etapa registrada na rastreabilidade.', 'Fechar', { duration: 3000 });
        },
        error: (e: Error) => {
          this.salvandoEtapa = false;
          const msgs = aplicarErrosCampos(this.etapaForm, e, { eventType: 'Etapa', date: 'Data' });
          this.snackBar.open(msgs.length ? msgs.join(' · ') : e.message, 'Fechar', { duration: 6000 });
        }
      });
  }

  formatDate(date: Date | string | undefined): string {
    if (!date) return '-';
    return new Date(date).toLocaleDateString('pt-BR');
  }

  getEventIcon(eventType: TimelineEventType): string {
    switch (eventType) {
      case 'SAFRA': return 'eco';
      case 'FAZENDA': return 'agriculture';
      case 'COLHEITA': return 'grass';
      case 'RECEBIMENTO': return 'move_to_inbox';
      case 'ARMAZEM': return 'warehouse';
      case 'QUALIDADE': return 'science';
      case 'CONTAINER': return 'inventory_2';
      case 'PORTO': return 'anchor';
      case 'NAVIO': return 'directions_boat';
      case 'EXPORTACAO': return 'description';
      case 'CLIENTE': return 'handshake';
      default: return 'circle';
    }
  }

  getEventColor(status: 'completed' | 'current' | 'pending'): string {
    switch (status) {
      case 'completed': return 'green';
      case 'current': return 'blue';
      case 'pending': return 'grey';
      default: return 'grey';
    }
  }

  getRiskColor(risk: RiskLevel): string {
    switch (risk) {
      case 'LOW': return 'green';
      case 'MEDIUM': return 'orange';
      case 'HIGH': return 'red';
      case 'CRITICAL': return 'red';
      default: return 'grey';
    }
  }

  getDocStatusColor(status: string): string {
    switch (status) {
      case 'valid': return 'green';
      case 'expired': return 'red';
      case 'pending': return 'orange';
      default: return 'grey';
    }
  }

  getComplianceStatusColor(status: string): string {
    switch (status) {
      case 'pass': return 'green';
      case 'fail': return 'red';
      case 'warning': return 'orange';
      default: return 'grey';
    }
  }

  getComplianceIcon(status: string): string {
    switch (status) {
      case 'pass': return 'check_circle';
      case 'fail': return 'cancel';
      case 'warning': return 'warning';
      default: return 'help';
    }
  }

  getScoreColor(score: number): string {
    if (score >= 80) return 'green';
    if (score >= 60) return 'yellow';
    return 'red';
  }

  trackByEventId(index: number, event: TimelineEvent): string {
    return event.id;
  }

  trackByNodeId(index: number, node: SupplyChainNode): string {
    return node.id;
  }
}
