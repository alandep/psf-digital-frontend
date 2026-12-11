import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTabsModule } from '@angular/material/tabs';

import { Cliente360Detalhe, Clientes360HttpService, SEGMENTO_LABEL, mensagemErroClientes } from '../../../../services/crm/clientes-360-http.service';
import { HasPermissionDirective } from '../../../../directives/has-permission.directive';
import { NovoClienteDialogComponent } from '../../dialogs/novo-cliente-dialog.component';

/** Visão 360 de um cliente: dados, exportações, oportunidades, risco e linha do tempo de interações. */
@Component({
  selector: 'app-customer-detail-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, ReactiveFormsModule, RouterLink, MatDialogModule, MatButtonModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatProgressBarModule, MatSelectModule, MatTabsModule, HasPermissionDirective],
  template: `
    <div class="head"><mat-icon>business</mat-icon><div class="t">@if (d(); as x) { <h2>{{ x.cliente.razaoSocial }}</h2>
      <p>{{ x.cliente.nomeFantasia }} · {{ x.cliente.pais }} · {{ x.cliente.documento }}</p> }</div>
      @if (d()) { <button mat-stroked-button *appHasPermission="'clientes/visao-360:edit'" (click)="editar()"><mat-icon>edit</mat-icon> Editar</button> }
      <button mat-icon-button (click)="ref.close(alterou)" aria-label="Fechar"><mat-icon>close</mat-icon></button></div>
    @if (carregando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (erro(); as e) { <div class="err"><mat-icon>error_outline</mat-icon>{{ e }}</div> }
      @if (d(); as x) {
        @let c = x.cliente;
        <div class="kpis">
          <div><b>{{ usd(c.receitaUsd) }}</b><span>Receita (USD)</span></div>
          <div><b>{{ c.exportacoesAtivas }} / {{ c.exportacoesTotal }}</b><span>Exportações ativas / total</span></div>
          <div><b>{{ c.scoreRisco ?? '—' }}</b><span>Score de risco @if (c.riscoScreening) { (screening {{ c.riscoScreening }}) }</span></div>
          <div><b>{{ c.recebimentosVencidos }}</b><span>Recebimentos vencidos</span></div>
          <div><b>{{ c.oportunidadesAbertas }}</b><span>Oportunidades · {{ usd(c.pipelineUsd) }}</span></div>
        </div>
        <mat-tab-group animationDuration="0ms">
          <mat-tab label="Dados">
            <div class="info">
              <div><span>Segmento</span>{{ c.segmento ? seg[c.segmento] : '—' }}</div><div><span>Status</span>{{ c.status }}</div>
              <div><span>Cidade</span>{{ c.cidade ?? '—' }}</div><div><span>Endereço</span>{{ c.endereco ?? '—' }}</div>
              <div><span>Contato</span>{{ c.contatoNome ?? '—' }}</div><div><span>E-mail</span>{{ c.contatoEmail ?? '—' }}</div>
              <div><span>Telefone</span>{{ c.contatoTelefone ?? '—' }}</div><div><span>Site</span>@if (c.website) { <a [href]="c.website" target="_blank" rel="noopener noreferrer">{{ c.website }}</a> } @else { — }</div>
              @if (c.observacoes) { <div class="full"><span>Observações</span>{{ c.observacoes }}</div> }
            </div>
          </mat-tab>
          <mat-tab label="Exportações ({{ x.exportacoes.length }})">
            @for (e of x.exportacoes; track e.id) {
              <div class="linha"><a [routerLink]="['/home-logged/exportacao/detalhes', e.id]" (click)="ref.close(alterou)">{{ e.referencia }}</a>
                <span class="pill">{{ e.status }}</span><span>{{ e.moeda }} {{ e.valor ?? '—' }}</span><span class="muted">{{ e.destino }} · {{ e.criadaEm | date: 'dd/MM/yyyy' }}</span></div>
            } @empty { <p class="muted">Nenhuma exportação.</p> }
          </mat-tab>
          <mat-tab label="Oportunidades ({{ x.oportunidades.length }})">
            @for (o of x.oportunidades; track o.id) {
              <div class="linha"><b>{{ o.titulo }}</b><span class="pill">{{ o.estagio }}</span><span>{{ o.moeda }} {{ o.valor ?? '—' }}</span>
                <span class="muted">{{ o.probabilidade ?? '—' }}% · {{ o.fechamentoPrevisto ? (o.fechamentoPrevisto | date: 'dd/MM/yyyy') : '—' }}</span></div>
            } @empty { <p class="muted">Nenhuma oportunidade vinculada.</p> }
          </mat-tab>
          <mat-tab label="Interações ({{ x.interacoes.length }})">
            <form [formGroup]="form" class="nova" *appHasPermission="'clientes/visao-360:edit'">
              <mat-form-field appearance="outline"><mat-label>Tipo</mat-label><mat-select formControlName="tipo">
                @for (t of tipos; track t.v) { <mat-option [value]="t.v">{{ t.l }}</mat-option> }</mat-select></mat-form-field>
              <mat-form-field appearance="outline" class="grow"><mat-label>Descrição</mat-label><input matInput formControlName="descricao" maxlength="2000"></mat-form-field>
              <button mat-flat-button color="primary" type="button" [disabled]="carregando()" (click)="registrar()"><mat-icon>add</mat-icon> Registrar</button>
            </form>
            @for (i of x.interacoes; track i.id) {
              <div class="linha"><span class="muted">{{ i.ocorridoEm | date: 'dd/MM/yyyy HH:mm' }}</span><span class="pill">{{ i.tipo }}</span><span class="grow">{{ i.descricao }}</span><span class="muted">{{ i.usuarioNome }}</span></div>
            } @empty { <p class="muted">Nenhuma interação registrada.</p> }
          </mat-tab>
        </mat-tab-group>
      }
    </mat-dialog-content>`,
  styles: [`
    .head { display: flex; align-items: center; gap: 12px; padding: 16px 24px 8px; mat-icon { color: #1565c0; } .t { flex: 1; } h2 { margin: 0; } p { margin: 2px 0 0; color: #757575; font-size: 13px; } }
    .err { display: flex; gap: 8px; background: #ffebee; color: #b71c1c; padding: 10px; border-radius: 8px; }
    .kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 12px; margin: 8px 0 12px;
      div { background: #f5f7fa; border-radius: 10px; padding: 10px 12px; display: flex; flex-direction: column; } b { font-size: 18px; } span { font-size: 12px; color: #757575; } }
    .info { display: grid; grid-template-columns: repeat(2, 1fr); gap: 10px 24px; padding: 12px 4px; div { display: flex; flex-direction: column; } span { font-size: 12px; color: #757575; } .full { grid-column: span 2; } }
    .linha { display: flex; align-items: center; gap: 12px; padding: 8px 4px; border-bottom: 1px solid #eee; font-size: 13px; a { color: #1565c0; cursor: pointer; } }
    .pill { background: #e3f2fd; color: #0d47a1; border-radius: 10px; padding: 2px 8px; font-size: 11px; }
    .muted { color: #757575; font-size: 12px; } .grow { flex: 1; }
    .nova { display: flex; gap: 8px; align-items: baseline; flex-wrap: wrap; padding-top: 12px; }
  `],
})
export class CustomerDetailDialogComponent implements OnInit {
  readonly ref = inject<MatDialogRef<CustomerDetailDialogComponent, boolean>>(MatDialogRef);
  private readonly data = inject<{ id: string }>(MAT_DIALOG_DATA);
  private readonly svc = inject(Clientes360HttpService);
  private readonly dialog = inject(MatDialog);
  private readonly destroyRef = inject(DestroyRef);
  readonly seg = SEGMENTO_LABEL;
  readonly tipos = [{ v: 'REUNIAO', l: 'Reunião' }, { v: 'LIGACAO', l: 'Ligação' }, { v: 'EMAIL', l: 'E-mail' },
    { v: 'VISITA', l: 'Visita' }, { v: 'PROPOSTA', l: 'Proposta' }, { v: 'OUTRO', l: 'Outro' }];
  readonly d = signal<Cliente360Detalhe | null>(null);
  readonly carregando = signal(true);
  readonly erro = signal<string | null>(null);
  alterou = false;
  readonly form = new FormGroup({
    tipo: new FormControl('REUNIAO', { nonNullable: true }),
    descricao: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.minLength(3)] }),
  });

  ngOnInit(): void { this.carregar(); }

  private carregar(): void {
    this.carregando.set(true);
    this.svc.obter(this.data.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (x) => { this.d.set(x); this.carregando.set(false); },
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroClientes(e)); },
    });
  }

  editar(): void {
    const x = this.d();
    if (!x) return;
    this.dialog.open(NovoClienteDialogComponent, { width: '820px', maxWidth: '96vw', maxHeight: '94vh', autoFocus: false, data: { cliente: x.cliente } })
      .afterClosed().subscribe((n) => { if (n) { this.d.set(n); this.alterou = true; } });
  }

  registrar(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    const v = this.form.getRawValue();
    this.carregando.set(true);
    this.svc.interacao(this.data.id, v.tipo, v.descricao.trim(), null).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (x) => { this.d.set(x); this.alterou = true; this.carregando.set(false); this.form.controls.descricao.reset(''); },
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroClientes(e)); },
    });
  }

  usd(v: number | null | undefined): string {
    return v === null || v === undefined ? '—' : v.toLocaleString('pt-BR', { style: 'currency', currency: 'USD' });
  }
}
