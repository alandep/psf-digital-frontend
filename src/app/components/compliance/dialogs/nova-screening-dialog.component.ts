import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AbstractControl, FormControl, FormGroup, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';

import { DueDiligenceHttpService, mensagemErroCompliance } from '../../../services/compliance/due-diligence-http.service';
import { RegulamentacoesHttpService } from '../../../services/compliance/regulamentacoes-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import { isValidCnpj, isValidCpf } from '../../../shared/validators/br-document.validators';
import {
  EntidadeCadastrada, ScreeningDetalhe, TIPO_SCREENING_LABEL, TipoEntidadePessoa, TipoScreening,
} from '../../../../types/due-diligence';

type CampoErro = { field?: string; message?: string };

/**
 * Nova Screening (Requisito 7). Entidade como combo dos cadastros (clientes/importadores, transportadoras e empresas);
 * ao escolher, tipo, país e documento são preenchidos. "Entidade não cadastrada" libera o nome digitado. CPF/CNPJ com
 * máscara e dígito verificador para o Brasil; Tax ID alfanumérico nos demais países.
 */
@Component({
  selector: 'app-nova-screening-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatButtonToggleModule, MatCheckboxModule,
    MatFormFieldModule, MatIconModule, MatInputModule, MatProgressBarModule, MatSelectModule, RefAutocompleteComponent,
    InputMaskDirective],
  template: `
    <h2 mat-dialog-title><mat-icon>person_search</mat-icon> Nova Screening</h2>
    @if (carregando() || salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (erro(); as e) {
        <div class="form-error" role="alert"><mat-icon>error_outline</mat-icon><div>{{ e }}
          @if (errosCampos().length) { <ul>@for (m of errosCampos(); track m) { <li>{{ m }}</li> }</ul> }</div></div>
      }
      <form [formGroup]="form" class="grid">
        <div class="span-2">
          @if (!naoCadastrada()) {
            <app-ref-autocomplete label="Nome da Entidade" formControlName="entityRef" [required]="true"
              [options]="opcoesEntidades()" [loading]="carregando()" placeholder="Buscar cliente, transportadora ou empresa..."></app-ref-autocomplete>
          } @else {
            <mat-form-field appearance="outline" class="full">
              <mat-label>Nome da Entidade</mat-label>
              <input matInput formControlName="entityName" required autocomplete="off">
              <mat-error>Informe o nome da entidade.</mat-error>
            </mat-form-field>
          }
          <mat-checkbox [checked]="naoCadastrada()" (change)="alternarNaoCadastrada($event.checked)">Entidade não cadastrada</mat-checkbox>
        </div>
        <div class="toggle-field">
          <span class="lbl">Tipo de Entidade *</span>
          <mat-button-toggle-group formControlName="entityType" aria-label="Tipo de entidade">
            <mat-button-toggle value="PESSOA"><mat-icon>person</mat-icon> Pessoa</mat-button-toggle>
            <mat-button-toggle value="EMPRESA"><mat-icon>business</mat-icon> Empresa</mat-button-toggle>
          </mat-button-toggle-group>
        </div>
        <app-ref-autocomplete label="País" formControlName="country" [required]="true" [options]="paises()"
          [loading]="carregando()" placeholder="Buscar país..."></app-ref-autocomplete>
        <mat-form-field appearance="outline">
          <mat-label>{{ rotuloDocumento() }}</mat-label>
          @if (mascara(); as m) {
            <input matInput [appMask]="m" formControlName="taxId" required autocomplete="off" [placeholder]="m === 'cpf' ? '000.000.000-00' : '00.000.000/0000-00'">
          } @else {
            <input matInput formControlName="taxId" required autocomplete="off" maxlength="30" placeholder="Tax ID / EIN / VAT">
          }
          <mat-error>{{ mensagemDocumento() }}</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Tipo de Screening</mat-label>
          <mat-select formControlName="screeningType" required>
            @for (t of tipos; track t.value) { <mat-option [value]="t.value">{{ t.label }}</mat-option> }
          </mat-select>
          <mat-error>Informe o tipo de screening.</mat-error>
        </mat-form-field>
        <app-ref-autocomplete label="Analista responsável" formControlName="analystId" [options]="analistas()"
          [loading]="carregando()" placeholder="Você, se vazio"></app-ref-autocomplete>
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" (click)="ref.close()">Cancelar</button>
      <button mat-flat-button color="primary" type="button" [disabled]="salvando() || carregando()" (click)="salvar()">
        <mat-icon>play_arrow</mat-icon> Iniciar Screening</button>
    </mat-dialog-actions>
  `,
  styles: [`
    h2 { display: flex; align-items: center; gap: 8px; }
    .grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 4px 16px; padding-top: 8px; }
    .span-2 { grid-column: span 2; } .full { width: 100%; }
    .toggle-field { display: flex; flex-direction: column; gap: 4px; margin-bottom: 16px; .lbl { font-size: 12px; color: #616161; } }
    .form-error { display: flex; gap: 8px; background: #ffebee; color: #b71c1c; padding: 10px; border-radius: 8px; margin-bottom: 8px; ul { margin: 4px 0 0; padding-left: 18px; } }
    @media (max-width: 720px) { .grid { grid-template-columns: 1fr; } .span-2 { grid-column: span 1; } }
  `],
})
export class NovaScreeningDialogComponent implements OnInit {
  readonly ref = inject<MatDialogRef<NovaScreeningDialogComponent, ScreeningDetalhe>>(MatDialogRef);
  private readonly svc = inject(DueDiligenceHttpService);
  private readonly refs = inject(RegulamentacoesHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly tipos = (Object.keys(TIPO_SCREENING_LABEL) as TipoScreening[]).map((v) => ({ value: v, label: TIPO_SCREENING_LABEL[v] }));
  readonly entidades = signal<EntidadeCadastrada[]>([]);
  readonly opcoesEntidades = computed<RefOption[]>(() => this.entidades().map((e) => ({
    value: e.id, nome: e.nome, codigo: e.origem === 'CLIENTE' ? 'Cliente' : e.origem === 'TRANSPORTADORA' ? 'Transportadora' : 'Empresa',
  })));
  readonly paises = signal<RefOption[]>([]);
  readonly analistas = signal<RefOption[]>([]);
  readonly naoCadastrada = signal(false);
  readonly carregando = signal(true);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly errosCampos = signal<string[]>([]);
  private readonly tipoPessoa = signal<TipoEntidadePessoa>('EMPRESA');
  private readonly pais = signal<string>('BR');

  readonly mascara = computed<'cpf' | 'cnpj' | null>(() => (this.pais() === 'BR' ? (this.tipoPessoa() === 'PESSOA' ? 'cpf' : 'cnpj') : null));
  readonly rotuloDocumento = computed(() => (this.mascara() === 'cpf' ? 'CPF' : this.mascara() === 'cnpj' ? 'CNPJ' : 'Tax ID'));

  readonly form = new FormGroup({
    entityRef: new FormControl('', { nonNullable: true }),
    entityName: new FormControl('', { nonNullable: true }),
    entityType: new FormControl<TipoEntidadePessoa>('EMPRESA', { nonNullable: true, validators: [Validators.required] }),
    country: new FormControl('BR', { nonNullable: true, validators: [Validators.required] }),
    taxId: new FormControl('', { nonNullable: true, validators: [Validators.required, (c) => this.validarDocumento(c)] }),
    screeningType: new FormControl<TipoScreening | ''>('', { nonNullable: true, validators: [Validators.required] }),
    analystId: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.atualizarValidadoresNome();
    const c = this.form.controls;
    c.entityType.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((t) => {
      this.tipoPessoa.set(t); c.taxId.setValue(''); c.taxId.updateValueAndValidity();
    });
    c.country.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((p) => {
      this.pais.set(p ?? ''); c.taxId.updateValueAndValidity();
    });
    c.entityRef.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((id) => this.aoEscolherEntidade(id));
    let pend = 3;
    const fim = () => { if (--pend === 0) this.carregando.set(false); };
    const falha = (e: unknown) => { this.erro.set(mensagemErroCompliance(e, 'Due Diligence')); fim(); };
    this.svc.entidades().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => { this.entidades.set(l); fim(); }, error: falha });
    this.refs.paises().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => { this.paises.set(l); fim(); }, error: falha });
    this.svc.analistas().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.analistas.set(l.map((a) => ({ value: a.id, nome: a.nome }))); fim(); }, error: falha,
    });
  }

  alternarNaoCadastrada(v: boolean): void {
    this.naoCadastrada.set(v);
    this.form.controls.entityRef.setValue('', { emitEvent: false });
    this.form.controls.entityName.setValue('');
    this.atualizarValidadoresNome();
  }

  private atualizarValidadoresNome(): void {
    const { entityRef, entityName } = this.form.controls;
    entityRef.setValidators(this.naoCadastrada() ? [] : [Validators.required]);
    entityName.setValidators(this.naoCadastrada() ? [Validators.required, Validators.minLength(2)] : []);
    entityRef.updateValueAndValidity({ emitEvent: false });
    entityName.updateValueAndValidity({ emitEvent: false });
  }

  /** Preenche tipo, país e documento a partir do cadastro (Requisito 7.3). */
  private aoEscolherEntidade(id: string): void {
    const e = this.entidades().find((x) => x.id === id);
    if (!e) return;
    const c = this.form.controls;
    c.entityName.setValue(e.nome);
    const doc = (e.documento ?? '').replace(/\D/g, '');
    const tipo: TipoEntidadePessoa = e.tipoPessoa ?? (doc.length === 11 ? 'PESSOA' : 'EMPRESA');
    c.entityType.setValue(tipo);
    if (e.pais && this.paises().some((p) => p.value === e.pais)) c.country.setValue(e.pais);
    if (e.documento) c.taxId.setValue(this.pais() === 'BR' ? doc : e.documento);
  }

  private validarDocumento(c: AbstractControl): ValidationErrors | null {
    const v = String(c.value ?? '').trim();
    if (!v) return null;
    const m = this.mascara?.();
    if (m === 'cpf') return isValidCpf(v) ? null : { documento: 'CPF inválido' };
    if (m === 'cnpj') return isValidCnpj(v) ? null : { documento: 'CNPJ inválido' };
    return /^[A-Za-z0-9][A-Za-z0-9 ./-]{2,29}$/.test(v) ? null : { documento: 'Tax ID inválido' };
  }

  mensagemDocumento(): string {
    const c = this.form.controls.taxId;
    return (c.getError('servidor') as string) ?? (c.getError('documento') as string) ?? `Informe o ${this.rotuloDocumento()}.`;
  }

  salvar(): void {
    if (this.salvando()) return;
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    const v = this.form.getRawValue();
    const nome = this.naoCadastrada() ? v.entityName.trim() : (this.entidades().find((e) => e.id === v.entityRef)?.nome ?? v.entityName);
    this.salvando.set(true);
    this.erro.set(null);
    this.errosCampos.set([]);
    this.svc.criar({
      entityName: nome, entityRef: this.naoCadastrada() ? null : v.entityRef, entityType: v.entityType, country: v.country,
      taxId: v.taxId, screeningType: v.screeningType as TipoScreening, analystId: v.analystId || null,
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => { this.salvando.set(false); this.ref.close(d); },
      error: (e: Error & { errors?: unknown }) => {
        this.salvando.set(false);
        const lista = Array.isArray(e.errors) ? (e.errors as CampoErro[]) : [];
        for (const it of lista) {
          const ctrl = it.field ? this.form.get(it.field) : null;
          if (ctrl) { ctrl.setErrors({ servidor: it.message }); ctrl.markAsTouched(); }
        }
        this.errosCampos.set(lista.map((i) => i.message ?? '').filter(Boolean));
        this.erro.set(mensagemErroCompliance(e, 'Due Diligence'));
      },
    });
  }
}
