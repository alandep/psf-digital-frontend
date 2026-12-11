import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  CATEGORIA_FORNECEDOR_LABEL, FornecedorDetalhe, FornecedoresHttpService, STATUS_FORNECEDOR_LABEL,
} from '../../../../services/supply-chain/fornecedores-http.service';
import { aplicarErrosCampos } from '../../../../services/http-erro';
import { toIsoDate } from '../../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import { HasPermissionDirective } from '../../../../directives/has-permission.directive';

const ROTULOS: Record<string, string> = {
  dataAuditoria: 'Data da auditoria', nota: 'Nota', entregasTotal: 'Entregas no período', entregasNoPrazo: 'Entregas no prazo',
};

/** Detalhe do fornecedor: score de risco explicado, histórico de auditorias e registro de nova avaliação. */
@Component({
  selector: 'app-supplier-detail-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  providers: [...PT_BR_DATE_PROVIDERS],
  imports: [DatePipe, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatDatepickerModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatProgressBarModule, MatTooltipModule, HasPermissionDirective],
  template: `
    @if (d(); as det) {
      @let f = det.fornecedor;
      <div class="dlg-head"><mat-icon>factory</mat-icon><div><h2>{{ f.razaoSocial }}</h2>
        <p>{{ f.documento }} · {{ f.pais }}{{ f.cidade ? ' · ' + f.cidade : '' }} · {{ cat[f.categoria] }}</p></div>
        <button mat-icon-button (click)="fechar()" aria-label="Fechar"><mat-icon>close</mat-icon></button></div>
      @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
      <mat-dialog-content>
        <div class="resumo">
          <div class="caixa" [class.alto]="f.altoRisco"><span class="v">{{ f.scoreRisco }}</span><span class="l">Score de risco</span></div>
          <div class="caixa"><span class="v">{{ st[f.status] }}</span><span class="l">Qualificação</span></div>
          <div class="caixa"><span class="v">{{ f.performanceEntrega !== null ? f.performanceEntrega + '%' : '—' }}</span><span class="l">Entregas no prazo (12m)</span></div>
          <div class="caixa" [class.alerta]="f.auditoriaVencida"><span class="v">{{ f.ultimaAuditoria ? (f.ultimaAuditoria | date:'dd/MM/yyyy') : 'Nunca' }}</span>
            <span class="l">Última auditoria{{ f.ultimaNota !== null ? ' (nota ' + f.ultimaNota + ')' : '' }}</span></div>
          <div class="caixa"><span class="v">{{ f.riscoScreening ?? 'Sem screening' }}</span><span class="l">Compliance (screening)</span></div>
        </div>
        <p class="nota">O score soma: auditoria (40% de 100 − nota; sem auditoria 25; vencida há mais de 12 meses +10), atrasos de entrega
          (30% do % atrasado; sem registro 10) e o risco do último screening de compliance do documento. Reprovado ou bloqueado: mínimo 80.</p>
        <div class="contato">
          @if (f.contatoNome) { <span><mat-icon>person</mat-icon>{{ f.contatoNome }}</span> }
          @if (f.email) { <span><mat-icon>mail</mat-icon><a [href]="'mailto:' + f.email">{{ f.email }}</a></span> }
          @if (f.telefone) { <span><mat-icon>call</mat-icon>{{ f.telefone }}</span> }
          <span><mat-icon>description</mat-icon>{{ f.contratosAtivos }} contrato(s) ativo(s)</span>
        </div>

        <h3>Auditorias e desempenho</h3>
        @if (det.avaliacoes.length === 0) { <p class="vazio">Nenhuma avaliação registrada.</p> }
        @else {
          <table class="tab"><thead><tr><th>Data</th><th>Nota</th><th>Entregas</th><th>No prazo</th><th>Observações</th><th>Por</th></tr></thead>
            <tbody>@for (a of det.avaliacoes; track a.id) {
              <tr><td>{{ a.dataAuditoria | date:'dd/MM/yyyy' }}</td><td>{{ a.nota }}</td><td>{{ a.entregasTotal }}</td>
                <td>{{ a.entregasNoPrazo }}</td><td>{{ a.observacoes || '—' }}</td><td>{{ a.usuarioNome || '—' }}</td></tr>
            }</tbody></table>
        }

        <ng-container *appHasPermission="'supply-chain/fornecedores:edit'">
          <h3>Registrar auditoria / avaliação</h3>
          @if (erro(); as e) { <div class="form-error" role="alert"><mat-icon>error_outline</mat-icon><div>{{ e }}
            @if (errosCampos().length) { <ul>@for (m of errosCampos(); track m) { <li>{{ m }}</li> }</ul> }</div></div> }
          <form [formGroup]="form" class="grid">
            <mat-form-field appearance="outline"><mat-label>Data da auditoria</mat-label>
              <input matInput [matDatepicker]="dp" formControlName="dataAuditoria" required placeholder="dd/mm/aaaa" [max]="hoje">
              <mat-datepicker-toggle matIconSuffix [for]="dp"></mat-datepicker-toggle><mat-datepicker #dp></mat-datepicker>
              <mat-error>Informe uma data válida (não futura).</mat-error></mat-form-field>
            <mat-form-field appearance="outline"><mat-label>Nota (0-100)</mat-label>
              <input matInput type="number" min="0" max="100" formControlName="nota" required><mat-error>Nota de 0 a 100.</mat-error></mat-form-field>
            <mat-form-field appearance="outline"><mat-label>Entregas no período</mat-label>
              <input matInput type="number" min="0" formControlName="entregasTotal"></mat-form-field>
            <mat-form-field appearance="outline"><mat-label>Entregas no prazo</mat-label>
              <input matInput type="number" min="0" formControlName="entregasNoPrazo">
              <mat-error>{{ form.controls.entregasNoPrazo.getError('servidor') ?? 'Não pode exceder o total.' }}</mat-error></mat-form-field>
            <mat-form-field appearance="outline" class="span-4"><mat-label>Observações</mat-label>
              <input matInput formControlName="observacoes" maxlength="2000"></mat-form-field>
          </form>
          <div class="acoes-form"><button mat-flat-button color="primary" [disabled]="salvando()" (click)="avaliar()">
            <mat-icon>fact_check</mat-icon> Registrar avaliação</button></div>
        </ng-container>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button *appHasPermission="'supply-chain/fornecedores:delete'" color="warn" (click)="ref.close({ acao: 'remover' })">
          <mat-icon>delete</mat-icon> Excluir</button>
        <button mat-stroked-button *appHasPermission="'supply-chain/fornecedores:edit'" (click)="ref.close({ acao: 'editar', detalhe: det })">
          <mat-icon>edit</mat-icon> Editar</button>
        <button mat-flat-button color="primary" (click)="fechar()">Fechar</button>
      </mat-dialog-actions>
    }`,
  styles: [`
    .dlg-head { display: flex; align-items: center; gap: 12px; padding: 16px 24px 8px; mat-icon { color: #e65100; } div { flex: 1; }
      h2 { margin: 0; color: #e65100; } p { margin: 2px 0 0; color: #757575; font-size: 13px; } }
    .resumo { display: grid; grid-template-columns: repeat(5, 1fr); gap: 8px; }
    .caixa { background: #fafafa; border-radius: 8px; padding: 10px; display: flex; flex-direction: column; gap: 2px;
      .v { font-size: 18px; font-weight: 700; color: #37474f; } .l { font-size: 11px; color: #757575; text-transform: uppercase; }
      &.alto .v { color: #c62828; } &.alerta .v { color: #e65100; } }
    .nota { font-size: 12px; color: #757575; margin: 8px 0; }
    .contato { display: flex; flex-wrap: wrap; gap: 16px; font-size: 13px; span { display: flex; align-items: center; gap: 4px; }
      mat-icon { font-size: 16px; width: 16px; height: 16px; color: #e65100; } }
    h3 { margin: 16px 0 8px; font-size: 15px; color: #37474f; }
    .tab { width: 100%; border-collapse: collapse; font-size: 13px; th, td { text-align: left; padding: 6px 8px; border-bottom: 1px solid #eee; }
      th { background: #fafafa; font-weight: 600; } }
    .vazio { color: #888; font-size: 13px; }
    .grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 4px 12px; } .span-4 { grid-column: span 4; }
    .acoes-form { display: flex; justify-content: flex-end; }
    .form-error { display: flex; gap: 8px; background: #ffebee; color: #b71c1c; padding: 10px; border-radius: 8px; margin-bottom: 8px; ul { margin: 4px 0 0; padding-left: 18px; } }
    @media (max-width: 760px) { .resumo, .grid { grid-template-columns: 1fr 1fr; } .span-4 { grid-column: span 2; } }
  `],
})
export class SupplierDetailDialogComponent implements OnInit {
  readonly ref = inject<MatDialogRef<SupplierDetailDialogComponent, { acao: 'editar' | 'remover' | 'alterado'; detalhe?: FornecedorDetalhe } | undefined>>(MatDialogRef);
  private readonly id = inject<{ id: string }>(MAT_DIALOG_DATA).id;
  private readonly svc = inject(FornecedoresHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly cat: Record<string, string | undefined> = CATEGORIA_FORNECEDOR_LABEL;
  readonly st: Record<string, string | undefined> = STATUS_FORNECEDOR_LABEL;
  readonly hoje = new Date();
  readonly d = signal<FornecedorDetalhe | null>(null);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly errosCampos = signal<string[]>([]);
  private alterado = false;

  readonly form = new FormGroup({
    dataAuditoria: new FormControl<Date | null>(new Date(), { validators: [Validators.required] }),
    nota: new FormControl<number | null>(null, { validators: [Validators.required, Validators.min(0), Validators.max(100)] }),
    entregasTotal: new FormControl<number>(0, { nonNullable: true, validators: [Validators.min(0)] }),
    entregasNoPrazo: new FormControl<number>(0, { nonNullable: true, validators: [Validators.min(0)] }),
    observacoes: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.svc.obter(this.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => this.d.set(d),
      error: (e: Error) => { this.erro.set(e.message); this.ref.close(); },
    });
  }

  avaliar(): void {
    this.form.markAllAsTouched();
    const v = this.form.getRawValue();
    if (Number(v.entregasNoPrazo) > Number(v.entregasTotal)) {
      this.form.controls.entregasNoPrazo.setErrors({ servidor: 'Não pode exceder o total de entregas' });
      return;
    }
    if (this.form.invalid || this.salvando()) return;
    this.salvando.set(true);
    this.erro.set(null);
    this.svc.avaliar(this.id, {
      dataAuditoria: toIsoDate(v.dataAuditoria)!, nota: Number(v.nota), entregasTotal: Number(v.entregasTotal) || 0,
      entregasNoPrazo: Number(v.entregasNoPrazo) || 0, observacoes: v.observacoes || null,
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => {
        this.salvando.set(false);
        this.d.set(d);
        this.alterado = true;
        this.form.reset({ dataAuditoria: new Date(), nota: null, entregasTotal: 0, entregasNoPrazo: 0, observacoes: '' });
      },
      error: (e: Error) => {
        this.salvando.set(false);
        this.errosCampos.set(aplicarErrosCampos(this.form, e, ROTULOS));
        this.erro.set(e.message);
      },
    });
  }

  fechar(): void { this.ref.close(this.alterado ? { acao: 'alterado' } : undefined); }
}
