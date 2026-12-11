import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { SaasAdminHttpService, SaasAssinatura, SaasParametro, SaasPlano } from '../../../services/super-admin/saas-admin-http.service';

export type SaasAcao = 'assinatura' | 'plano' | 'suspender' | 'parametros';
export interface SaasAcaoData { acao: SaasAcao; orgId?: string; empresa?: string; planCode?: string | null; }

const STATUS_FATURA: Record<string, string> = {
  PAID: 'Paga', RECEIVED: 'Recebida', CONFIRMED: 'Confirmada', OPEN: 'Em aberto', PENDING: 'Pendente', OVERDUE: 'Vencida',
  FAILED: 'Falhou', REFUNDED: 'Estornada'
};

/** Ações do Command Center sobre um Tenant e parâmetros financeiros. Todas chamam o backend real. */
@Component({
  selector: 'app-saas-acoes-dialog',
  standalone: true,
  imports: [CommonModule, FormsModule, MatDialogModule, MatButtonModule, MatIconModule, MatFormFieldModule, MatInputModule,
    MatSelectModule, MatProgressBarModule],
  template: `
    <h2 mat-dialog-title>{{ titulo }}</h2>
    @if (carregando || salvando) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content class="saas-dlg">
      @switch (data.acao) {
        @case ('assinatura') {
          @if (assin; as a) {
            <div class="grid">
              <div><span>Plano</span><strong>{{ a.planName }} ({{ a.intervalo === 'ANNUAL' ? 'anual' : 'mensal' }})</strong></div>
              <div><span>Status</span><strong>{{ a.status }}</strong></div>
              <div><span>Valor</span><strong>{{ a.valor | currency:'BRL' }}</strong></div>
              <div><span>Valor cobrado</span><strong>{{ a.valorCobrado | currency:'BRL' }}{{ a.cupom ? ' (cupom ' + a.cupom + ')' : '' }}</strong></div>
              <div><span>Período atual</span><strong>{{ a.inicioPeriodo | date:'dd/MM/yyyy' }} – {{ a.fimPeriodo | date:'dd/MM/yyyy' }}</strong></div>
              <div><span>Próxima cobrança</span><strong>{{ (a.proximaCobranca | date:'dd/MM/yyyy') || '—' }}</strong></div>
              <div><span>Fim do trial</span><strong>{{ (a.fimTrial | date:'dd/MM/yyyy') || '—' }}</strong></div>
              <div><span>Pagamento</span><strong>{{ a.formaPagamento || '—' }} {{ a.cartao || '' }}</strong></div>
              <div><span>Gateway (Asaas)</span><strong>{{ a.gatewayVinculado ? 'Vinculado' : 'Não vinculado' }}</strong></div>
              <div><span>Cancelamento</span><strong>{{ a.cancelarNoFimDoPeriodo ? 'No fim do período' : '—' }}</strong></div>
            </div>
            @if (a.motivoSuspensao) {
              <div class="aviso erro"><mat-icon>block</mat-icon> Suspensa em {{ a.suspensaEm | date:'dd/MM/yyyy HH:mm' }}: {{ a.motivoSuspensao }}</div>
            }
            <h3>Últimas faturas</h3>
            @if (a.faturas.length === 0) { <p class="vazio">Nenhuma fatura emitida.</p> }
            @for (f of a.faturas; track $index) {
              <div class="fatura">
                <span>{{ f.periodo || f.numero || '—' }}</span>
                <span>{{ f.vencimento | date:'dd/MM/yyyy' }}</span>
                <span>{{ f.valor | currency:'BRL' }}</span>
                <span class="st st-{{ f.status }}">{{ statusFatura(f.status) }}</span>
                @if (f.url) { <a [href]="f.url" target="_blank" rel="noopener">abrir</a> } @else { <span></span> }
              </div>
            }
          }
        }
        @case ('plano') {
          <p>Empresa: <strong>{{ data.empresa }}</strong>. A troca segue o mesmo fluxo do cliente: atualiza a franquia na hora e,
            se houver assinatura no gateway, o novo valor vale a partir da próxima cobrança.</p>
          <mat-form-field appearance="outline" class="full">
            <mat-label>Novo plano</mat-label>
            <mat-select [(ngModel)]="plano">
              @for (p of planos; track p.code) {
                <mat-option [value]="p.code">{{ p.name }} — {{ p.mensal | currency:'BRL' }}/mês</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field appearance="outline" class="full">
            <mat-label>Periodicidade</mat-label>
            <mat-select [(ngModel)]="intervalo">
              <mat-option [value]="null">Manter a atual</mat-option>
              <mat-option value="MONTHLY">Mensal</mat-option>
              <mat-option value="ANNUAL">Anual</mat-option>
            </mat-select>
          </mat-form-field>
        }
        @case ('suspender') {
          <div class="aviso erro"><mat-icon>warning</mat-icon> {{ data.empresa }} perde o acesso ao EIP (somente a tela de assinatura
            fica disponível) até ser reativada. A cobrança no gateway não é cancelada.</div>
          <mat-form-field appearance="outline" class="full">
            <mat-label>Motivo da suspensão</mat-label>
            <textarea matInput rows="3" maxlength="500" [(ngModel)]="motivo" required></textarea>
            <mat-hint>Registrado na trilha de auditoria</mat-hint>
          </mat-form-field>
        }
        @case ('parametros') {
          <p>Valores usados na saúde financeira e no unit economics. Custos de IA e OCR vêm do consumo real no Vertex AI.</p>
          @for (p of params; track p.chave) {
            <mat-form-field appearance="outline" class="full">
              <mat-label>{{ p.rotulo }}</mat-label>
              <input matInput type="number" min="0" step="0.01" [(ngModel)]="p.valor">
            </mat-form-field>
          }
        }
      }
      @if (erro) { <div class="aviso erro"><mat-icon>error_outline</mat-icon> {{ erro }}</div> }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close [disabled]="salvando">{{ data.acao === 'assinatura' ? 'Fechar' : 'Cancelar' }}</button>
      @if (data.acao !== 'assinatura') {
        <button mat-raised-button [color]="data.acao === 'suspender' ? 'warn' : 'primary'" (click)="confirmar()"
                [disabled]="salvando || !valido()">
          {{ data.acao === 'suspender' ? 'Suspender' : data.acao === 'plano' ? 'Alterar plano' : 'Salvar' }}
        </button>
      }
    </mat-dialog-actions>
  `,
  styles: [`
    .saas-dlg { min-width: min(560px, 90vw); }
    .full { width: 100%; }
    .grid { display: grid; grid-template-columns: 1fr 1fr; gap: 10px 20px; margin-bottom: 12px; }
    .grid div { display: flex; flex-direction: column; } .grid span { font-size: 12px; color: #757575; }
    .fatura { display: grid; grid-template-columns: 1.2fr 1fr 1fr 1fr .5fr; gap: 8px; padding: 6px 0; border-bottom: 1px solid #eee; font-size: 13px; }
    .st-PAID, .st-RECEIVED, .st-CONFIRMED { color: #2e7d32; } .st-OVERDUE, .st-FAILED { color: #c62828; }
    .aviso { display: flex; gap: 8px; align-items: center; padding: 10px 12px; border-radius: 8px; margin: 8px 0; font-size: 13px; }
    .aviso.erro { background: #ffebee; color: #c62828; } .vazio { color: #757575; }
  `]
})
export class SaasAcoesDialogComponent implements OnInit {
  data = inject<SaasAcaoData>(MAT_DIALOG_DATA);
  private ref = inject(MatDialogRef<SaasAcoesDialogComponent>);
  private http = inject(SaasAdminHttpService);
  assin: SaasAssinatura | null = null;
  planos: SaasPlano[] = [];
  params: SaasParametro[] = [];
  plano: string | null = null;
  intervalo: string | null = null;
  motivo = '';
  carregando = false;
  salvando = false;
  erro: string | null = null;

  get titulo(): string {
    return { assinatura: `Assinatura — ${this.data.empresa}`, plano: 'Alterar plano', suspender: 'Suspender empresa',
      parametros: 'Parâmetros financeiros do SaaS' }[this.data.acao];
  }

  ngOnInit(): void {
    const fim = { next: () => (this.carregando = false), error: (e: Error) => { this.carregando = false; this.erro = e.message; } };
    this.carregando = this.data.acao !== 'suspender';
    if (this.data.acao === 'assinatura') {
      this.http.assinatura(this.data.orgId!).subscribe({ ...fim, next: (a) => { this.assin = a; this.carregando = false; } });
    } else if (this.data.acao === 'plano') {
      this.plano = this.data.planCode ?? null;
      this.http.planos().subscribe({ ...fim, next: (p) => { this.planos = p; this.carregando = false; } });
    } else if (this.data.acao === 'parametros') {
      this.http.parametros().subscribe({ ...fim, next: (p) => { this.params = p.map((x) => ({ ...x })); this.carregando = false; } });
    }
  }

  statusFatura(s: string): string { return STATUS_FATURA[s] ?? s; }

  valido(): boolean {
    switch (this.data.acao) {
      case 'plano': return !!this.plano && (this.plano !== this.data.planCode || !!this.intervalo);
      case 'suspender': return this.motivo.trim().length >= 5;
      case 'parametros': return this.params.every((p) => p.valor !== null && p.valor >= 0);
      default: return false;
    }
  }

  confirmar(): void {
    this.salvando = true;
    this.erro = null;
    const ok = { next: () => { this.salvando = false; this.ref.close(true); }, error: (e: Error) => { this.salvando = false; this.erro = e.message; } };
    if (this.data.acao === 'plano') {
      this.http.alterarPlano(this.data.orgId!, this.plano!, this.intervalo).subscribe(ok);
    } else if (this.data.acao === 'suspender') {
      this.http.suspender(this.data.orgId!, this.motivo.trim()).subscribe(ok);
    } else {
      const v: Record<string, number> = {};
      this.params.forEach((p) => (v[p.chave] = Number(p.valor)));
      this.http.salvarParametros(v).subscribe({ ...ok, next: () => { this.salvando = false; this.ref.close(true); } });
    }
  }
}
