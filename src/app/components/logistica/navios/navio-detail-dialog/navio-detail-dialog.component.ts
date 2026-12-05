import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatDialogModule, MatDialogRef, MAT_DIALOG_DATA } from '@angular/material/dialog';

import { NaviosHttpService, mensagemErroNavio } from '../../../../services/logistics/navios-http.service';
import {
  NAVIO_STATUS_LABEL, NAVIO_TIPO_LABEL,
  NavioDetalhe, NavioEmbarqueVinculado, NavioEscala, NavioIa, NavioStatus, NavioTipo
} from '../../../../../types/navios';

export interface NavioDetailDialogData {
  id: string;
}

const PAPEL_ESCALA: Record<string, string> = { ORIGEM: 'Origem', TRANSBORDO: 'Transbordo', DESTINO: 'Destino' };
const STATUS_EMBARQUE: Record<string, string> = {
  PLANEJADO: 'Planejado', EM_TRANSITO: 'Em trânsito', ENTREGUE: 'Entregue', CANCELADO: 'Cancelado'
};

@Component({
  selector: 'app-navio-detail-dialog',
  standalone: true,
  imports: [
    CommonModule,
    MatButtonModule,
    MatIconModule,
    MatTabsModule,
    MatTooltipModule,
    MatProgressBarModule,
    MatDialogModule
  ],
  templateUrl: './navio-detail-dialog.component.html',
  styleUrls: ['./navio-detail-dialog.component.scss']
})
export class NavioDetailDialogComponent implements OnInit {
  private readonly svc = inject(NaviosHttpService);
  private readonly router = inject(Router);
  private readonly dialogRef = inject(MatDialogRef<NavioDetailDialogComponent>);
  private readonly destroyRef = inject(DestroyRef);
  readonly data = inject<NavioDetailDialogData>(MAT_DIALOG_DATA);

  navio: NavioDetalhe | null = null;
  carregando = true;
  erro = '';

  escalas: NavioEscala[] = [];
  escalasCarregando = true;
  escalasErro = '';

  embarques: NavioEmbarqueVinculado[] = [];
  embarquesCarregando = true;
  embarquesErro = '';

  ia: NavioIa | null = null;
  iaCarregando = false;
  iaErro = '';

  ngOnInit(): void {
    this.carregar();
  }

  carregar(): void {
    this.carregando = true;
    this.erro = '';
    this.svc.obter(this.data.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (n) => { this.navio = n; this.ia = n.ia ?? null; this.carregando = false; },
      error: (e: unknown) => { this.erro = mensagemErroNavio(e); this.carregando = false; }
    });
    this.carregarEscalas();
    this.carregarEmbarques();
  }

  carregarEscalas(): void {
    this.escalasCarregando = true;
    this.escalasErro = '';
    this.svc.escalas(this.data.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.escalas = l ?? []; this.escalasCarregando = false; },
      error: (e: unknown) => { this.escalasErro = mensagemErroNavio(e); this.escalasCarregando = false; }
    });
  }

  carregarEmbarques(): void {
    this.embarquesCarregando = true;
    this.embarquesErro = '';
    this.svc.embarques(this.data.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.embarques = l ?? []; this.embarquesCarregando = false; },
      error: (e: unknown) => { this.embarquesErro = mensagemErroNavio(e); this.embarquesCarregando = false; }
    });
  }

  /** Gera (ou lê do cache) o resumo de IA, sob demanda, por consumir a franquia de IA. */
  gerarIa(): void {
    this.iaCarregando = true;
    this.iaErro = '';
    this.svc.ia(this.data.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => { this.ia = r; this.iaCarregando = false; },
      error: (e: unknown) => { this.iaErro = mensagemErroNavio(e); this.iaCarregando = false; }
    });
  }

  abrirEmbarque(shipmentId: string): void {
    this.dialogRef.close();
    this.router.navigate(['/home-logged/logistica/embarque/detalhes', shipmentId]);
  }

  /** Motivo do Sem_Dados do campo, quando houver. */
  motivo(campo: string, padrao = 'Sem dados'): string {
    return this.navio?.semDados?.[campo] ?? padrao;
  }

  getVesselTypeLabel(type: NavioTipo | null | undefined): string {
    return type ? NAVIO_TIPO_LABEL[type] ?? type : '—';
  }

  getStatusLabel(status: NavioStatus): string {
    return NAVIO_STATUS_LABEL[status] ?? status;
  }

  getStatusIcon(status: NavioStatus): string {
    const map: Record<NavioStatus, string> = { EM_TRANSITO: 'sailing', NO_PORTO: 'anchor', SEM_VIAGEM: 'do_not_disturb_on' };
    return map[status] || 'directions_boat';
  }

  papel(role: string): string { return PAPEL_ESCALA[role] ?? role; }
  statusEmbarque(s: string): string { return STATUS_EMBARQUE[s] ?? s; }

  /** Datas do contrato chegam como aaaa-MM-dd; evita deslocar por fuso. */
  formatDate(date: string | null | undefined): string {
    if (!date) return '';
    const [a, m, d] = date.substring(0, 10).split('-');
    return a && m && d ? `${d}/${m}/${a}` : '';
  }

  formatNumber(value: number | null | undefined): string {
    return value === null || value === undefined ? '' : new Intl.NumberFormat('pt-BR').format(value);
  }
}
