import { ChangeDetectionStrategy, ChangeDetectorRef, Component, Input, forwardRef, inject } from '@angular/core';
import {
  AbstractControl, ControlValueAccessor, FormControl, NG_VALIDATORS, NG_VALUE_ACCESSOR, ReactiveFormsModule,
  ValidationErrors, Validator
} from '@angular/forms';
import { MatAutocompleteModule, MatAutocompleteSelectedEvent } from '@angular/material/autocomplete';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { RefOption, refLabel } from '../../../services/referencias/referencias.types';

const MAX_VISIBLE = 50;

export function normalizeRef(s: string | null | undefined): string {
  return (s ?? '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').trim().toLowerCase();
}

/**
 * Combo com busca local para listas grandes (país, porto, importador, produto).
 * O valor do formulário é `RefOption.value`. Só aceita itens da lista: ao sair do campo com
 * texto que não corresponde a nenhum item, o campo é limpo e o erro `refInvalid` é marcado.
 */
@Component({
  selector: 'app-ref-autocomplete',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, MatFormFieldModule, MatInputModule, MatAutocompleteModule],
  providers: [
    { provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => RefAutocompleteComponent), multi: true },
    { provide: NG_VALIDATORS, useExisting: forwardRef(() => RefAutocompleteComponent), multi: true }
  ],
  template: `
    <mat-form-field appearance="outline" class="ref-field">
      <mat-label>{{ label }}</mat-label>
      <input matInput type="text" autocomplete="off"
             [formControl]="text"
             [matAutocomplete]="auto"
             [placeholder]="placeholder"
             [required]="required"
             (input)="onTyping()"
             (blur)="onBlur()">
      <mat-autocomplete #auto="matAutocomplete" (optionSelected)="onSelected($event)" autoActiveFirstOption>
        @for (o of filtered; track o.value) {
          <mat-option [value]="o.value">{{ labelOf(o) }}</mat-option>
        }
        @if (filtered.length === 0) {
          <mat-option disabled>{{ loading ? 'Carregando...' : 'Nenhum resultado' }}</mat-option>
        }
      </mat-autocomplete>
      @if (invalidText) {
        <mat-error>Selecione um item da lista</mat-error>
      }
    </mat-form-field>
  `,
  styles: [`:host { display: block; } .ref-field { width: 100%; }`]
})
export class RefAutocompleteComponent implements ControlValueAccessor, Validator {
  private readonly cdr = inject(ChangeDetectorRef);

  @Input() label = '';
  @Input() placeholder = 'Buscar...';
  @Input() required = false;
  @Input() loading = false;

  private _options: RefOption[] = [];
  @Input() set options(v: RefOption[] | null | undefined) {
    this._options = v ?? [];
    this.syncTextFromValue();
    this.refilter();
  }
  get options(): RefOption[] { return this._options; }

  readonly text = new FormControl<string>('', { nonNullable: true });
  filtered: RefOption[] = [];
  invalidText = false;

  private value = '';
  private typed = false;
  private onChange: (v: string) => void = () => {};
  private onTouched: () => void = () => {};
  private onValidatorChange: () => void = () => {};

  labelOf = refLabel;

  /** Encontra a opção pelo texto digitado (rótulo, nome ou código, sem acento/caixa). */
  matchByText(raw: string): RefOption | undefined {
    const t = normalizeRef(raw);
    if (!t) return undefined;
    return this._options.find((o) => normalizeRef(refLabel(o)) === t)
      ?? this._options.find((o) => normalizeRef(o.nome) === t)
      ?? this._options.find((o) => !!o.codigo && normalizeRef(o.codigo) === t);
  }

  private refilter(): void {
    const t = normalizeRef(this.text.value);
    const list = t
      ? this._options.filter((o) => normalizeRef(o.nome).includes(t) || normalizeRef(o.codigo).includes(t))
      : this._options;
    this.filtered = list.slice(0, MAX_VISIBLE);
  }

  private syncTextFromValue(): void {
    if (this.typed) return;
    const opt = this._options.find((o) => o.value === this.value);
    // Valor legado fora da lista: mostra o texto original sem acusar erro até o usuário editar.
    this.text.setValue(opt ? refLabel(opt) : this.value, { emitEvent: false });
  }

  onTyping(): void {
    this.typed = true;
    this.invalidText = false;
    this.text.setErrors(null);
    this.refilter();
    if (this.value !== '') {
      this.value = '';
      this.onChange('');
    }
    this.onValidatorChange();
  }

  onSelected(e: MatAutocompleteSelectedEvent): void {
    const opt = this._options.find((o) => o.value === e.option.value);
    this.typed = false;
    this.invalidText = false;
    this.value = opt?.value ?? '';
    this.text.setValue(refLabel(opt), { emitEvent: false });
    this.onChange(this.value);
    this.onValidatorChange();
    this.refilter();
  }

  onBlur(): void {
    this.onTouched();
    if (!this.typed) return;
    const raw = this.text.value;
    if (!raw.trim()) {
      this.typed = false;
      this.invalidText = false;
      this.value = '';
      this.onChange('');
    } else {
      const opt = this.matchByText(raw);
      if (opt) {
        this.typed = false;
        this.invalidText = false;
        this.value = opt.value;
        this.text.setValue(refLabel(opt), { emitEvent: false });
        this.onChange(opt.value);
      } else {
        this.typed = false;
        this.invalidText = true;
        this.value = '';
        this.text.setValue('', { emitEvent: false });
        this.text.setErrors({ refInvalid: true });
        this.text.markAsTouched();
        this.onChange('');
      }
    }
    this.onValidatorChange();
    this.refilter();
    this.cdr.markForCheck();
  }

  // ControlValueAccessor
  writeValue(v: string | null): void {
    this.value = v ?? '';
    this.typed = false;
    this.invalidText = false;
    this.syncTextFromValue();
    this.refilter();
    this.cdr.markForCheck();
  }
  registerOnChange(fn: (v: string) => void): void { this.onChange = fn; }
  registerOnTouched(fn: () => void): void { this.onTouched = fn; }
  setDisabledState(disabled: boolean): void {
    if (disabled) this.text.disable({ emitEvent: false }); else this.text.enable({ emitEvent: false });
    this.cdr.markForCheck();
  }

  // Validator
  validate(_: AbstractControl): ValidationErrors | null {
    return this.invalidText ? { refInvalid: true } : null;
  }
  registerOnValidatorChange(fn: () => void): void { this.onValidatorChange = fn; }
}
