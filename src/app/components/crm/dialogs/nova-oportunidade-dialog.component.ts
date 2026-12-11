import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';

import {
  ESTAGIOS, ESTAGIO_LABEL, Estagio, MOEDAS, Oportunidade, PROBABILIDADE_PADRAO, PipelineHttpService,
} from '../../../services/crm/pipeline-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { ConfiguracoesHttpService } from '../../../services/admin/configuracoes-http.service';
import { aplicarErrosCampos } from '../../../services/http-erro';
import { parseIsoDate, toIsoDate } from '../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import { AplicacaoIa, PreencherComIaComponent } from '../../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';

const ROTULOS: Record<string, string> = {
  titulo: 'Título', clienteId: 'Cliente', valor: 'Valor estimado', moeda: 'Moeda', probabilidade: 'Probabilidade',
  estagio: 'Estágio', fechamentoPrevisto: 'Previsão de fechamento', responsavelId: 'Responsável', produtoId: 'Produto',
  descricao: 'Descrição', motivoPerda: 'Motivo da perda',
};

/**
 * Nova Oportunidade / edição. Cliente, produto e responsável vêm de combos do EIP; previsão com datepicker
 * (aceita digitação dd/mm/aaaa). Console de IA: o usuário descreve a negociação e a IA sugere os campos.
 */
@Component({
  selector: 'app-nova-oportunidade-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  providers: [...PT_BR_DATE_PROVIDERS],
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatDatepickerModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatProgressBarModule, MatSelectModule, RefAutocompleteComponent, PreencherComIaComponent],
  template: `
    <div class="dlg-head"><mat-icon>add_circle</mat-icon><div><h2>{{ op ? 'Editar Oportunidade' : 'Nova Oportunidade' }}</h2>
      <p>Registre uma oportunidade no pipeline</p></div>
      <button mat-icon-button (click)="ref.close()" aria-label="Fechar"><mat-icon>close</mat-icon></button></div>
    @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (!op) {
        <app-preencher-com-ia [descrever]="descreverTexto" [rotulos]="rotulos" (aplicado)="aplicarIa($event)"
          descricao="Descreva a negociação em texto. A IA sugere cliente, valor, estágio, produto e previsão."
          exemploTexto="Ex.: Cargill quer 50 mil t de soja para março/2026, US$ 21 mi, em negociação, 70% de chance"></app-preencher-com-ia>
      }
      @if (erro(); as e) { <div class="form-error" role="alert"><mat-icon>error_outline</mat-icon><div>{{ e }}
        @if (errosCampos().length) { <ul>@for (m of errosCampos(); track m) { <li>{{ m }}</li> }</ul> }</div></div> }
      <form [formGroup]="form" class="grid">
        <mat-form-field appearance="outline" class="span-2"><mat-label>Título</mat-label><mat-icon matPrefix>title</mat-icon>
          <input matInput formControlName="titulo" required maxlength="200" placeholder="Ex.: Contrato Soja Safra 2026">
          <mat-error>{{ msg('titulo', 'Informe o título (mínimo 3 caracteres).') }}</mat-error></mat-form-field>
        <app-ref-autocomplete label="Cliente" formControlName="clienteId" [required]="true" [options]="clientes()" [loading]="carregando()"
          placeholder="Buscar cliente..."></app-ref-autocomplete>
        <div class="valor">
          <mat-form-field appearance="outline" class="moeda"><mat-label>Moeda</mat-label>
            <mat-select formControlName="moeda">@for (m of moedas; track m) { <mat-option [value]="m">{{ m }}</mat-option> }</mat-select></mat-form-field>
          <mat-form-field appearance="outline" class="flex"><mat-label>Valor Estimado</mat-label><mat-icon matPrefix>attach_money</mat-icon>
            <input matInput type="number" formControlName="valor" required min="0.01" step="0.01">
            <mat-error>{{ msg('valor', 'Informe um valor maior que zero.') }}</mat-error></mat-form-field>
        </div>
        <mat-form-field appearance="outline"><mat-label>Estágio</mat-label>
          <mat-select formControlName="estagio">@for (e of estagios; track e) { <mat-option [value]="e">{{ estagioLabel[e] }}</mat-option> }</mat-select></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Probabilidade (%)</mat-label><mat-icon matPrefix>percent</mat-icon>
          <input matInput type="number" formControlName="probabilidade" min="0" max="100" step="5">
          <mat-error>{{ msg('probabilidade', 'Use 0 a 100.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Previsão de Fechamento</mat-label>
          <input matInput [matDatepicker]="picker" formControlName="fechamentoPrevisto" placeholder="dd/mm/aaaa">
          <mat-datepicker-toggle matIconSuffix [for]="picker"></mat-datepicker-toggle><mat-datepicker #picker></mat-datepicker>
          <mat-error>{{ msg('fechamentoPrevisto', 'Data inválida.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Responsável</mat-label><mat-icon matPrefix>person</mat-icon>
          <mat-select formControlName="responsavelId"><mat-option [value]="''">Eu (usuário atual)</mat-option>
            @for (u of responsaveis(); track u.value) { <mat-option [value]="u.value">{{ u.nome }}</mat-option> }</mat-select></mat-form-field>
        <app-ref-autocomplete label="Produto" formControlName="produtoId" [options]="produtos()" placeholder="Buscar produto..."></app-ref-autocomplete>
        @if (form.controls.estagio.value === 'PERDIDA') {
          <mat-form-field appearance="outline" class="span-2"><mat-label>Motivo da perda</mat-label>
            <input matInput formControlName="motivoPerda" required maxlength="500"><mat-error>{{ msg('motivoPerda', 'Informe o motivo da perda.') }}</mat-error></mat-form-field>
        }
        <mat-form-field appearance="outline" class="span-2"><mat-label>Descrição / condições</mat-label>
          <textarea matInput rows="2" formControlName="descricao" maxlength="2000"></textarea></mat-form-field>
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button (click)="ref.close()">Cancelar</button>
      <button mat-flat-button color="primary" [disabled]="salvando()" (click)="salvar()"><mat-icon>save</mat-icon>
        {{ op ? 'Salvar' : 'Criar Oportunidade' }}</button>
    </mat-dialog-actions>`,
  styles: [`
    .dlg-head { display: flex; align-items: center; gap: 12px; padding: 16px 24px 8px; mat-icon { color: #1565c0; } div { flex: 1; }
      h2 { margin: 0; color: #1565c0; } p { margin: 2px 0 0; color: #757575; font-size: 13px; } }
    .grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 4px 16px; padding-top: 8px; align-items: start; }
    .span-2 { grid-column: span 2; } .valor { display: flex; gap: 8px; } .moeda { width: 100px; } .flex { flex: 1; }
    .form-error { display: flex; gap: 8px; background: #ffebee; color: #b71c1c; padding: 10px; border-radius: 8px; margin-bottom: 8px; ul { margin: 4px 0 0; padding-left: 18px; } }
    @media (max-width: 720px) { .grid { grid-template-columns: 1fr; } .span-2 { grid-column: span 1; } }
  `],
})
export class NovaOportunidadeDialogComponent implements OnInit {
  readonly ref = inject<MatDialogRef<NovaOportunidadeDialogComponent, Oportunidade>>(MatDialogRef);
  readonly op = inject<{ oportunidade?: Oportunidade } | null>(MAT_DIALOG_DATA, { optional: true })?.oportunidade;
  private readonly svc = inject(PipelineHttpService);
  private readonly configuracoes = inject(ConfiguracoesHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly rotulos = ROTULOS;
  readonly estagios = ESTAGIOS;
  readonly estagioLabel: Record<string, string | undefined> = ESTAGIO_LABEL;
  readonly moedas = MOEDAS;
  readonly descreverTexto = (t: string) => this.svc.porTexto(t);
  readonly clientes = signal<RefOption[]>([]);
  readonly produtos = signal<RefOption[]>([]);
  readonly responsaveis = signal<RefOption[]>([]);
  readonly carregando = signal(true);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly errosCampos = signal<string[]>([]);

  readonly form = new FormGroup({
    titulo: new FormControl(this.op?.titulo ?? '', { nonNullable: true, validators: [Validators.required, Validators.minLength(3)] }),
    clienteId: new FormControl(this.op?.clienteId ?? '', { nonNullable: true, validators: [Validators.required] }),
    moeda: new FormControl(this.op?.moeda ?? 'USD', { nonNullable: true }),
    valor: new FormControl<number | null>(this.op?.valor ?? null, { validators: [Validators.required, Validators.min(0.01)] }),
    estagio: new FormControl<Estagio>(this.op?.estagio ?? 'PROSPECCAO', { nonNullable: true }),
    probabilidade: new FormControl<number | null>(this.op?.probabilidade ?? PROBABILIDADE_PADRAO.PROSPECCAO,
      { validators: [Validators.min(0), Validators.max(100)] }),
    fechamentoPrevisto: new FormControl<Date | null>(parseIsoDate(this.op?.fechamentoPrevisto)),
    responsavelId: new FormControl(this.op?.responsavelId ?? '', { nonNullable: true }),
    produtoId: new FormControl(this.op?.produtoId ?? '', { nonNullable: true }),
    motivoPerda: new FormControl(this.op?.motivoPerda ?? '', { nonNullable: true }),
    descricao: new FormControl(this.op?.descricao ?? '', { nonNullable: true }),
  });

  ngOnInit(): void {
    if (!this.op) {
      this.configuracoes.efetivas().pipe(takeUntilDestroyed(this.destroyRef)).subscribe((c) => {
        const m = c['geral.moeda_padrao'];
        if (m && MOEDAS.includes(m) && !this.form.controls.moeda.dirty) this.form.controls.moeda.setValue(m);
      });
    }
    this.svc.opcoes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (o) => { this.clientes.set(o.clientes); this.produtos.set(o.produtos); this.responsaveis.set(o.responsaveis); this.carregando.set(false); },
      error: (e: Error) => { this.carregando.set(false); this.erro.set(e.message); },
    });
    this.form.controls.estagio.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((e) => {
      if (e === 'GANHA' || e === 'PERDIDA' || !this.form.controls.probabilidade.dirty) {
        this.form.controls.probabilidade.setValue(PROBABILIDADE_PADRAO[e]);
      }
    });
  }

  aplicarIa(a: AplicacaoIa): void {
    const ordem = [...a.sugestoes].sort((x, y) => (x.field === 'estagio' ? -1 : y.field === 'estagio' ? 1 : 0));
    for (const s of ordem) {
      const c = this.form.get(s.field);
      if (!c || !s.value) continue;
      if (s.field === 'fechamentoPrevisto') c.setValue(parseIsoDate(s.value));
      else if (s.field === 'valor' || s.field === 'probabilidade') c.setValue(Number(s.value));
      else c.setValue(s.value);
      c.markAsDirty();
    }
  }

  msg(campo: string, padrao: string): string {
    return (this.form.get(campo)?.getError('servidor') as string) ?? padrao;
  }

  salvar(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.salvando()) return;
    const v = this.form.getRawValue();
    if (v.estagio === 'PERDIDA' && !v.motivoPerda.trim()) {
      this.form.controls.motivoPerda.setErrors({ required: true });
      return;
    }
    const req = {
      titulo: v.titulo, clienteId: v.clienteId, valor: Number(v.valor), moeda: v.moeda, estagio: v.estagio,
      probabilidade: v.probabilidade === null ? null : Number(v.probabilidade), fechamentoPrevisto: toIsoDate(v.fechamentoPrevisto),
      responsavelId: v.responsavelId || null, produtoId: v.produtoId || null, descricao: v.descricao || null,
      motivoPerda: v.estagio === 'PERDIDA' ? v.motivoPerda : null, version: this.op?.version,
    };
    this.salvando.set(true);
    this.erro.set(null);
    const obs = this.op ? this.svc.atualizar(this.op.id, req) : this.svc.criar(req);
    obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (o) => { this.salvando.set(false); this.ref.close(o); },
      error: (e: Error) => {
        this.salvando.set(false);
        this.errosCampos.set(aplicarErrosCampos(this.form, e, ROTULOS));
        this.erro.set(e.message);
      },
    });
  }
}
