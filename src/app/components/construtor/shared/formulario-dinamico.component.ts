import { ChangeDetectionStrategy, Component, DestroyRef, EventEmitter, Input, OnChanges, Output, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AbstractControl, FormControl, FormGroup, ReactiveFormsModule, ValidationErrors, ValidatorFn, Validators } from '@angular/forms';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';

import { ConstrutorHttpService } from '../../../services/construtor/construtor-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { parseIsoDate, toIsoDate } from '../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import { InputMaskDirective, MaskType } from '../../../shared/directives/input-mask.directive';
import { isValidCnpj, isValidCpf } from '../../../shared/validators/br-document.validators';
import { CampoTela, DefinicaoTela, FonteReferencia } from '../../../../types/telas-geradas';

const MASCARA: Partial<Record<string, MaskType>> = { CPF: 'cpf', CNPJ: 'cnpj', CPF_CNPJ: 'cpfcnpj', TELEFONE: 'telefone', CEP: 'cep', NCM: 'ncm' };

function documento(tipo: string): ValidatorFn {
  return (c: AbstractControl): ValidationErrors | null => {
    const d = String(c.value ?? '').replace(/\D/g, '');
    if (!d) return null;
    switch (tipo) {
      case 'CPF': return isValidCpf(d) ? null : { formato: 'CPF inválido' };
      case 'CNPJ': return isValidCnpj(d) ? null : { formato: 'CNPJ inválido' };
      case 'CPF_CNPJ': return (d.length === 11 ? isValidCpf(d) : d.length === 14 && isValidCnpj(d)) ? null : { formato: 'CPF/CNPJ inválido' };
      case 'TELEFONE': return d.length >= 10 && d.length <= 13 ? null : { formato: 'Telefone inválido' };
      case 'CEP': return d.length === 8 ? null : { formato: 'CEP inválido' };
      case 'NCM': return d.length === 8 ? null : { formato: 'NCM deve ter 8 dígitos' };
      default: return null;
    }
  };
}

/**
 * Renderiza uma tela gerada a partir da definição declarativa: máscaras de CPF/CNPJ/telefone/CEP/NCM, datas com
 * calendário pt-BR (clique ou digitação), combos dos cadastros do EIP e listas de opções. Nada é HTML vindo da IA.
 */
@Component({
  selector: 'app-formulario-dinamico',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, MatCheckboxModule, MatDatepickerModule, MatFormFieldModule, MatInputModule, MatSelectModule,
    RefAutocompleteComponent, InputMaskDirective],
  providers: PT_BR_DATE_PROVIDERS,
  template: `
    <form [formGroup]="form" class="fd-grid">
      @for (c of definicao?.campos ?? []; track c.chave) {
        @if (c.secao && ($first || c.secao !== definicao!.campos[$index - 1].secao)) { <h4 class="fd-secao">{{ c.secao }}</h4> }
        <div class="fd-item" [class.span-2]="c.largura === 2">
          @switch (c.tipo) {
            @case ('REFERENCIA') {
              <app-ref-autocomplete [label]="c.rotulo" [formControlName]="c.chave" [required]="c.obrigatorio"
                [options]="opcoes()[c.fonte!] ?? []" placeholder="Buscar..."></app-ref-autocomplete>
            }
            @case ('SELECAO') {
              <mat-form-field appearance="outline" class="full"><mat-label>{{ c.rotulo }}</mat-label>
                <mat-select [formControlName]="c.chave" [required]="c.obrigatorio">
                  @if (!c.obrigatorio) { <mat-option value="">—</mat-option> }
                  @for (o of c.opcoes; track o) { <mat-option [value]="o">{{ o }}</mat-option> }
                </mat-select>
                @if (c.ajuda) { <mat-hint>{{ c.ajuda }}</mat-hint> }
                <mat-error>{{ erro(c) }}</mat-error></mat-form-field>
            }
            @case ('BOOLEANO') { <mat-checkbox [formControlName]="c.chave" class="fd-check">{{ c.rotulo }}</mat-checkbox> }
            @case ('DATA') {
              <mat-form-field appearance="outline" class="full"><mat-label>{{ c.rotulo }}</mat-label>
                <input matInput [matDatepicker]="dp" [formControlName]="c.chave" [required]="c.obrigatorio" placeholder="dd/mm/aaaa">
                <mat-datepicker-toggle matIconSuffix [for]="dp"></mat-datepicker-toggle><mat-datepicker #dp></mat-datepicker>
                <mat-error>{{ erro(c) }}</mat-error></mat-form-field>
            }
            @case ('TEXTO_LONGO') {
              <mat-form-field appearance="outline" class="full"><mat-label>{{ c.rotulo }}</mat-label>
                <textarea matInput rows="3" [formControlName]="c.chave" [required]="c.obrigatorio" maxlength="4000"></textarea>
                @if (c.ajuda) { <mat-hint>{{ c.ajuda }}</mat-hint> }
                <mat-error>{{ erro(c) }}</mat-error></mat-form-field>
            }
            @default {
              <mat-form-field appearance="outline" class="full"><mat-label>{{ c.rotulo }}</mat-label>
                @if (mascara(c); as m) {
                  <input matInput [appMask]="m" [formControlName]="c.chave" [required]="c.obrigatorio" autocomplete="off">
                } @else {
                  <input matInput [type]="tipoInput(c)" [formControlName]="c.chave" [required]="c.obrigatorio" autocomplete="off"
                    [attr.step]="c.tipo === 'MOEDA' ? '0.01' : null" maxlength="300">
                }
                @if (c.tipo === 'MOEDA') { <span matTextPrefix>$&nbsp;</span> }
                @if (c.tipo === 'PERCENTUAL') { <span matTextSuffix>%</span> }
                @if (c.ajuda) { <mat-hint>{{ c.ajuda }}</mat-hint> }
                <mat-error>{{ erro(c) }}</mat-error></mat-form-field>
            }
          }
        </div>
      }
    </form>`,
  styles: [`
    .fd-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 4px 16px; }
    .span-2, .fd-secao { grid-column: span 2; } .full { width: 100%; }
    .fd-secao { margin: 8px 0 4px; color: #4527a0; font-size: 14px; border-bottom: 1px solid #ede7f6; padding-bottom: 4px; }
    .fd-check { display: block; margin: 12px 0 20px; }
    @media (max-width: 720px) { .fd-grid { grid-template-columns: 1fr; } .span-2, .fd-secao { grid-column: span 1; } }
  `],
})
export class FormularioDinamicoComponent implements OnChanges {
  private readonly svc = inject(ConstrutorHttpService);
  private readonly destroyRef = inject(DestroyRef);

  @Input() definicao: DefinicaoTela | null = null;
  @Input() valores: Record<string, unknown> | null = null;
  @Output() readonly formPronto = new EventEmitter<FormGroup>();

  form = new FormGroup<Record<string, AbstractControl>>({});
  readonly opcoes = signal<Partial<Record<FonteReferencia, RefOption[]>>>({});

  ngOnChanges(): void {
    const g: Record<string, AbstractControl> = {};
    for (const c of this.definicao?.campos ?? []) {
      const v = this.valores?.[c.chave];
      const vs: ValidatorFn[] = c.obrigatorio && c.tipo !== 'BOOLEANO' ? [Validators.required] : [];
      if (c.tipo === 'EMAIL') vs.push(Validators.email);
      if (MASCARA[c.tipo]) vs.push(documento(c.tipo));
      const inicial = c.tipo === 'DATA' ? parseIsoDate((v as string) ?? null) : c.tipo === 'BOOLEANO' ? v === true || v === 'true' : v ?? '';
      g[c.chave] = new FormControl(inicial, vs);
      if (c.tipo === 'REFERENCIA' && c.fonte && !this.opcoes()[c.fonte]) this.carregar(c.fonte);
    }
    this.form = new FormGroup(g);
    this.formPronto.emit(this.form);
  }

  private carregar(f: FonteReferencia): void {
    this.opcoes.set({ ...this.opcoes(), [f]: [] });
    this.svc.referencias(f).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => this.opcoes.set({ ...this.opcoes(), [f]: l }), error: () => undefined,
    });
  }

  /** Valores prontos para o BFF (datas ISO, documentos e máscaras como digitados; o servidor normaliza). */
  valor(): Record<string, unknown> {
    const out: Record<string, unknown> = {};
    for (const c of this.definicao?.campos ?? []) {
      const v = this.form.get(c.chave)?.value;
      out[c.chave] = c.tipo === 'DATA' ? toIsoDate(v as Date | null) : v;
    }
    return out;
  }

  aplicarErros(erros: { field?: string; message?: string }[]): void {
    for (const e of erros) {
      const ctrl = e.field ? this.form.get(e.field) : null;
      if (ctrl) { ctrl.setErrors({ servidor: e.message }); ctrl.markAsTouched(); }
    }
  }

  mascara(c: CampoTela): MaskType | null { return MASCARA[c.tipo] ?? null; }
  tipoInput(c: CampoTela): string { return c.tipo === 'EMAIL' ? 'email' : ['NUMERO', 'MOEDA', 'PERCENTUAL'].includes(c.tipo) ? 'number' : 'text'; }
  erro(c: CampoTela): string {
    const ctrl = this.form.get(c.chave);
    return (ctrl?.getError('servidor') as string) ?? (ctrl?.getError('formato') as string)
      ?? (ctrl?.hasError('email') ? 'E-mail inválido' : ctrl?.hasError('required') ? 'Campo obrigatório' : 'Valor inválido');
  }
}
