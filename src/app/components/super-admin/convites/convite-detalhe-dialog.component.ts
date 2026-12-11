import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Observable } from 'rxjs';
import { formatarTelefone, nomePais } from '../../../shared/data/paises';
import {
  ConvitesHttpService, DetalheConvite, OpcoesConvite, ROTULOS_EVENTO, STATUS_CONVITE
} from '../../../services/super-admin/convites-http.service';
import { ConfirmarAcaoDialogComponent } from '../../admin/usuarios/confirmar-acao-dialog/confirmar-acao-dialog.component';

/** Detalhe do convite: dados, uso do Tenant, histórico e ações (enviar, prorrogar, revogar, dados demonstrativos). */
@Component({
  selector: 'app-convite-detalhe-dialog',
  standalone: true,
  imports: [CommonModule, FormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule,
    MatIconModule, MatProgressBarModule, MatTooltipModule],
  template: `
    <h2 mat-dialog-title>{{ d()?.convite?.nome ?? 'Convite' }}
      @if (d(); as x) { <span class="chip" [style.color]="st(x.convite.status).color" [style.background]="st(x.convite.status).bg">{{ st(x.convite.status).label }}</span> }
    </h2>
    @if (ocupado()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (erro()) { <div class="erro"><mat-icon>error_outline</mat-icon> {{ erro() }}</div> }
      @if (d(); as x) {
        <div class="cols">
          <section>
            <h3>Convidado e empresa</h3>
            <dl>
              <dt>E-mail</dt><dd>{{ x.convite.email }}</dd>
              <dt>Telefone</dt><dd>{{ tel(x.convite.telefone) }}</dd>
              <dt>Empresa</dt><dd>{{ x.convite.empresa }}</dd>
              <dt>País</dt><dd>{{ pais(x.convite.pais) }}</dd>
              @if (x.convite.cnpj) { <dt>CNPJ</dt><dd>{{ x.convite.cnpj }}</dd> }
              @if (x.convite.taxId) { <dt>{{ x.convite.taxIdType || 'Fiscal' }}</dt><dd>{{ x.convite.taxId }}</dd> }
              @if (x.convite.segmento) { <dt>Segmento</dt><dd>{{ x.convite.segmento }}</dd> }
              <dt>Módulos</dt><dd>{{ modulosTexto(x.convite.modulos) }}</dd>
              <dt>Limites</dt><dd>IA {{ x.convite.limiteIa ?? 'plano' }} · OCR {{ x.convite.limiteOcr ?? 'plano' }}</dd>
              @if (x.convite.observacoes) { <dt>Observações</dt><dd>{{ x.convite.observacoes }}</dd> }
            </dl>
          </section>
          <section>
            <h3>Experimentação</h3>
            <dl>
              <dt>Período</dt><dd>{{ x.convite.diasTeste }} dias</dd>
              <dt>Enviado</dt><dd>{{ x.convite.enviadoEm ? (x.convite.enviadoEm | date:'dd/MM/yyyy HH:mm') + ' (' + x.convite.envios + 'x)' : '—' }}</dd>
              @if (x.convite.status === 'PENDENTE' || x.convite.status === 'EXPIRADO') {
                <dt>Link válido até</dt><dd>{{ x.convite.linkValidoAte | date:'dd/MM/yyyy HH:mm' }}</dd>
              }
              <dt>Primeiro acesso</dt><dd>{{ (x.convite.ativadoEm | date:'dd/MM/yyyy HH:mm') || '—' }}</dd>
              <dt>Trial até</dt><dd>{{ (x.convite.trialFim | date:'dd/MM/yyyy') || '—' }}</dd>
              @if (x.convite.revogadoEm) { <dt>Revogado</dt><dd>{{ x.convite.revogadoEm | date:'dd/MM/yyyy' }} — {{ x.convite.motivoRevogacao }}</dd> }
              @if (x.convite.convertidoEm) { <dt>Convertido</dt><dd>{{ x.convite.convertidoEm | date:'dd/MM/yyyy' }}</dd> }
              <dt>Dados demo</dt><dd>{{ x.registrosDemo ? x.registrosDemo + ' registros' : (x.convite.dadosDemo ? 'solicitados' : 'não') }}</dd>
            </dl>
            @if (x.uso; as u) {
              <h3>Uso</h3>
              <div class="uso">
                <div><strong>{{ u.acessos }}</strong><span>acessos</span></div>
                <div><strong>{{ u.exportacoesCriadas }}</strong><span>exportações</span></div>
                <div><strong>{{ u.usosIa }}</strong><span>usos de IA</span></div>
                <div><strong>{{ u.paginasOcr }}</strong><span>páginas OCR</span></div>
                <div><strong>{{ u.eventosProduto }}</strong><span>eventos</span></div>
              </div>
              <p class="hint">Último acesso: {{ (u.ultimoAcesso | date:'dd/MM/yyyy HH:mm') || '—' }} · Assinatura: {{ u.assinaturaStatus || '—' }}{{ u.pagante ? ' (pagante)' : '' }}</p>
            }
          </section>
        </div>

        @if (prorrogando()) {
          <div class="inline">
            <mat-form-field appearance="outline"><mat-label>Prorrogar por</mat-label>
              <mat-select [(ngModel)]="diasProrrogar">
                @for (n of [7, 14, 30]; track n) { <mat-option [value]="n">{{ n }} dias</mat-option> }
              </mat-select></mat-form-field>
            <button mat-raised-button color="primary" (click)="prorrogar()" [disabled]="ocupado()">Confirmar</button>
            <button mat-button (click)="prorrogando.set(false)">Cancelar</button>
          </div>
        }
        @if (revogando()) {
          <div class="inline">
            <mat-form-field appearance="outline" class="grow"><mat-label>Motivo da revogação</mat-label>
              <input matInput [(ngModel)]="motivo" maxlength="300"></mat-form-field>
            <button mat-raised-button color="warn" (click)="revogar()" [disabled]="ocupado() || motivo.trim().length < 5">Revogar</button>
            <button mat-button (click)="revogando.set(false)">Cancelar</button>
          </div>
        }

        <h3>Histórico</h3>
        <ul class="hist">
          @for (e of x.eventos; track e.id) {
            <li><span class="quando">{{ e.em | date:'dd/MM/yyyy HH:mm' }}</span>
              <strong>{{ rotuloEvento(e.tipo) }}</strong>
              @if (e.detalhe) { <span class="det">{{ e.detalhe }}</span> }
              @if (e.usuario) { <span class="det">· {{ e.usuario }}</span> }</li>
          } @empty { <li>Sem eventos.</li> }
        </ul>
      }
    </mat-dialog-content>
    <mat-dialog-actions>
      @if (d(); as x) {
        @if (podeEnviar(x.convite.status)) {
          <button mat-stroked-button color="primary" (click)="enviar()" [disabled]="ocupado()">
            <mat-icon>send</mat-icon> {{ x.convite.envios ? 'Reenviar' : 'Enviar' }}</button>
        }
        @if (x.convite.status === 'ATIVADO') {
          <button mat-stroked-button (click)="prorrogando.set(true); revogando.set(false)" [disabled]="ocupado()"><mat-icon>update</mat-icon> Prorrogar</button>
          @if (x.registrosDemo) {
            <button mat-stroked-button (click)="removerDemo()" [disabled]="ocupado()"><mat-icon>delete_sweep</mat-icon> Remover dados demo</button>
          } @else {
            <button mat-stroked-button (click)="gerarDemo()" [disabled]="ocupado()"><mat-icon>dataset</mat-icon> Gerar dados demo</button>
          }
        }
        @if (x.convite.status !== 'REVOGADO' && x.convite.status !== 'CONVERTIDO') {
          <button mat-stroked-button color="warn" (click)="revogando.set(true); prorrogando.set(false)" [disabled]="ocupado()"><mat-icon>block</mat-icon> Revogar</button>
        }
      }
      <span class="spacer"></span>
      <button mat-button (click)="fechar()">Fechar</button>
    </mat-dialog-actions>
  `,
  styles: [`mat-dialog-content { min-width: min(760px, 92vw); }
    h2 { display: flex; align-items: center; gap: 10px; }
    h3 { margin: 14px 0 8px; font-size: .8rem; font-weight: 700; letter-spacing: .04em; text-transform: uppercase; color: #1565c0; }
    .cols { display: grid; grid-template-columns: 1fr 1fr; gap: 24px; }
    dl { display: grid; grid-template-columns: 120px 1fr; gap: 6px 10px; margin: 0; font-size: .88rem; }
    dt { color: #78909c; } dd { margin: 0; color: #263238; word-break: break-word; }
    .uso { display: grid; grid-template-columns: repeat(5, 1fr); gap: 8px; }
    .uso div { background: #f5f8fc; border-radius: 8px; padding: 8px; text-align: center; display: flex; flex-direction: column; }
    .uso strong { font-size: 1.1rem; color: #263238; } .uso span { font-size: .72rem; color: #78909c; }
    .hint { font-size: .8rem; color: #78909c; margin: 8px 0 0; }
    .inline { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; margin-top: 12px; .grow { flex: 1 1 280px; } }
    .hist { list-style: none; padding: 0; margin: 0; font-size: .86rem; display: grid; gap: 6px; }
    .hist li { display: flex; gap: 8px; flex-wrap: wrap; } .quando { color: #78909c; min-width: 120px; } .det { color: #546e7a; }
    .chip { display: inline-block; padding: 3px 10px; border-radius: 14px; font-size: .74rem; font-weight: 600; }
    .erro { display: flex; gap: 6px; align-items: center; color: #c62828; font-size: 13px; margin-bottom: 8px; }
    .spacer { flex: 1; }
    mat-dialog-actions { flex-wrap: wrap; gap: 6px; }
    @media (max-width: 680px) { .cols { grid-template-columns: 1fr; } .uso { grid-template-columns: repeat(3, 1fr); } }`]
})
export class ConviteDetalheDialogComponent implements OnInit {
  data = inject<{ id: string; opcoes: OpcoesConvite }>(MAT_DIALOG_DATA);
  private ref = inject(MatDialogRef<ConviteDetalheDialogComponent>);
  private http = inject(ConvitesHttpService);
  private dialog = inject(MatDialog);
  readonly d = signal<DetalheConvite | null>(null);
  readonly ocupado = signal(false);
  readonly erro = signal<string | null>(null);
  readonly prorrogando = signal(false);
  readonly revogando = signal(false);
  diasProrrogar = 7;
  motivo = '';
  private alterado = false;

  ngOnInit(): void { this.carregar(); }

  private carregar(): void {
    this.ocupado.set(true);
    this.http.detalhe(this.data.id).subscribe({
      next: (x) => { this.d.set(x); this.ocupado.set(false); },
      error: (e: Error) => { this.erro.set(e.message); this.ocupado.set(false); }
    });
  }

  st(s: string): { label: string; color: string; bg: string } {
    const x = STATUS_CONVITE.find((y) => y.valor === s);
    return x ? { label: x.rotulo, color: x.color, bg: x.bg } : { label: s, color: '#616161', bg: '#f5f5f5' };
  }
  rotuloEvento(t: string): string { return ROTULOS_EVENTO[t] ?? t; }
  modulosTexto(l: string[]): string { return l.map((m) => this.data.opcoes.modulos[m] ?? m).join(', ') || '—'; }
  tel(t: string | null): string { return formatarTelefone(t); }
  pais(c: string): string { return nomePais(c); }
  podeEnviar(s: string): boolean { return s === 'RASCUNHO' || s === 'PENDENTE' || s === 'EXPIRADO'; }

  private acao<T>(o: Observable<T>): void {
    this.ocupado.set(true);
    this.erro.set(null);
    o.subscribe({
      next: () => { this.alterado = true; this.prorrogando.set(false); this.revogando.set(false); this.carregar(); },
      error: (e: Error) => { this.erro.set(e.message); this.ocupado.set(false); }
    });
  }

  enviar(): void {
    const c = this.d()!.convite;
    this.dialog.open(ConfirmarAcaoDialogComponent, {
      width: '440px', data: {
        title: c.envios ? 'Reenviar convite?' : 'Enviar convite agora?', icon: 'forward_to_inbox', iconColor: '#2196f3',
        confirmText: c.envios ? 'Reenviar' : 'Enviar', confirmColor: 'primary',
        message: `Um e-mail com ${c.envios ? 'um novo' : 'o'} link de ativação será enviado para ${c.email}.${c.envios ? ' O link anterior deixa de valer.' : ''}`
      }
    }).afterClosed().subscribe((ok) => { if (ok) { this.acao(this.http.enviar(c.id)); } });
  }
  prorrogar(): void { this.acao(this.http.prorrogar(this.data.id, this.diasProrrogar)); }
  revogar(): void { this.acao(this.http.revogar(this.data.id, this.motivo.trim())); }
  gerarDemo(): void { this.acao(this.http.gerarDemo(this.data.id)); }
  removerDemo(): void { this.acao(this.http.removerDemo(this.data.id)); }
  fechar(): void { this.ref.close(this.alterado); }
}
