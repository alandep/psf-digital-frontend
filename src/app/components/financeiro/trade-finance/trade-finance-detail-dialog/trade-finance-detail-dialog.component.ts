import { Component, Inject, OnInit, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { TradeFinanceHttpService, InstrumentoTf } from '../../../../services/finance/trade-finance-http.service';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import { toIsoDate } from '../../../../shared/date/date-utils';
import { CommonModule } from '@angular/common';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatChipsModule } from '@angular/material/chips';
import { MatTabsModule } from '@angular/material/tabs';
import { MatDividerModule } from '@angular/material/divider';
import { MatDialogModule, MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import {
  TradeFinanceInstrument,
  InstrumentType,
  InstrumentStatus,
  TradeFinanceTimelineEvent
} from '../../../../../types/trade-finance';

export interface TradeFinanceDetailDialogData {
  instrument: TradeFinanceInstrument;
}

@Component({
  selector: 'app-trade-finance-detail-dialog',
  standalone: true,
  imports: [
    CommonModule,
    MatCardModule,
    MatButtonModule,
    MatIconModule,
    MatChipsModule,
    MatTabsModule,
    MatDividerModule,
    MatDialogModule,
    FormsModule,
    MatFormFieldModule,
    MatInputModule,
    MatDatepickerModule,
    MatSnackBarModule
  ],
  providers: [...PT_BR_DATE_PROVIDERS],
  templateUrl: './trade-finance-detail-dialog.component.html',
  styleUrls: ['./trade-finance-detail-dialog.component.scss']
})
export class TradeFinanceDetailDialogComponent implements OnInit {

  instrument: InstrumentoTf;
  timeline: TradeFinanceTimelineEvent[] = [];
  private readonly service = inject(TradeFinanceHttpService);
  private readonly snack = inject(MatSnackBar);
  private readonly ref = inject(MatDialogRef<TradeFinanceDetailDialogComponent>);
  private alterado = false;
  emendaDescricao = '';
  emendaValor: number | null = null;
  emendaVencimento: Date | null = null;
  processando = false;

  /** Próximos status válidos a partir do status registrado. */
  get proximos(): { status: InstrumentStatus; rotulo: string }[] {
    const s = this.instrument.statusRegistrado ?? this.instrument.status;
    const m: Record<string, { status: InstrumentStatus; rotulo: string }[]> = {
      EM_NEGOCIACAO: [{ status: 'PENDENTE', rotulo: 'Aguardando banco' }, { status: 'ATIVA', rotulo: 'Ativar' }, { status: 'CANCELADA', rotulo: 'Cancelar' }],
      PENDENTE: [{ status: 'ATIVA', rotulo: 'Ativar' }, { status: 'CANCELADA', rotulo: 'Cancelar' }],
      ATIVA: [{ status: 'UTILIZADA', rotulo: 'Marcar utilizada' }, { status: 'CANCELADA', rotulo: 'Cancelar' }]
    };
    return m[s] ?? [];
  }

  get emVigor(): boolean {
    return ['EM_NEGOCIACAO', 'PENDENTE', 'ATIVA'].includes(this.instrument.statusRegistrado ?? this.instrument.status);
  }

  private atualizar(i: InstrumentoTf, msg: string): void {
    this.instrument = i;
    this.timeline = i.timelineEvents ?? [];
    this.alterado = true;
    this.processando = false;
    this.snack.open(msg, 'OK', { duration: 3000 });
  }

  mudarStatus(s: InstrumentStatus): void {
    this.processando = true;
    this.service.mudarStatus(this.instrument.id, s, null).subscribe({
      next: (i) => this.atualizar(i, 'Status atualizado.'),
      error: (e: Error) => { this.processando = false; this.snack.open(e.message, 'Fechar', { duration: 5000 }); }
    });
  }

  registrarEmenda(): void {
    if (!this.emendaDescricao.trim()) return;
    this.processando = true;
    this.service.emendar(this.instrument.id, this.emendaDescricao.trim(), this.emendaValor, toIsoDate(this.emendaVencimento)).subscribe({
      next: (i) => { this.emendaDescricao = ''; this.emendaValor = null; this.emendaVencimento = null; this.atualizar(i, 'Emenda registrada.'); },
      error: (e: Error) => { this.processando = false; this.snack.open(e.message, 'Fechar', { duration: 5000 }); }
    });
  }

  editar(): void {
    this.ref.close({ editar: true });
  }

  fechar(): void {
    this.ref.close({ alterado: this.alterado });
  }

  constructor(@Inject(MAT_DIALOG_DATA) public data: TradeFinanceDetailDialogData) {
    this.instrument = data.instrument as InstrumentoTf;
  }

  ngOnInit(): void {
    this.timeline = this.instrument.timelineEvents;
  }

  getTypeLabel(type: InstrumentType): string {
    const map: Record<InstrumentType, string> = {
      'LC': 'Carta de Crédito',
      'COBRANCA_DOCUMENTARIA': 'Cobrança Doc.',
      'GARANTIA_BANCARIA': 'Garantia Bancária',
      'SBLC': 'Standby LC',
      'AVAL': 'Aval Bancário'
    };
    return map[type] || type;
  }

  getStatusColor(status: InstrumentStatus): string {
    const map: Record<InstrumentStatus, string> = {
      'ATIVA': 'status-ativa',
      'PENDENTE': 'status-pendente',
      'VENCIDA': 'status-vencida',
      'CANCELADA': 'status-cancelada',
      'EM_NEGOCIACAO': 'status-negociacao',
      'UTILIZADA': 'status-utilizada'
    };
    return map[status] || '';
  }

  formatCurrency(value: number, currency: string = 'USD'): string {
    return new Intl.NumberFormat('pt-BR', { style: 'currency', currency }).format(value);
  }

  formatDate(date: Date | string | null): string {
    if (!date) return '-';
    const s = String(date);
    return (/^\d{4}-\d{2}-\d{2}$/.test(s) ? new Date(s + 'T00:00:00') : new Date(date)).toLocaleDateString('pt-BR');
  }
}
