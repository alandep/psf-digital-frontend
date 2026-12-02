import { ChangeDetectionStrategy, ChangeDetectorRef, Component, Input, forwardRef, inject } from '@angular/core';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { RefOption, refLabel } from '../../../services/referencias/referencias.types';

/** mat-select para listas pequenas (incoterm, modal, unidade, moeda). Valor = `RefOption.value`. */
@Component({
  selector: 'app-ref-select',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatFormFieldModule, MatSelectModule],
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => RefSelectComponent), multi: true }],
  template: `
    <mat-form-field appearance="outline" class="ref-field">
      <mat-label>{{ label }}</mat-label>
      <mat-select [value]="value" [required]="required" [disabled]="disabled"
                  (selectionChange)="onSelect($event.value)" (closed)="onTouched()">
        @if (!required) { <mat-option value="">Nenhum</mat-option> }
        @if (legacy) { <mat-option [value]="legacy" disabled>{{ legacy }}</mat-option> }
        @for (o of options; track o.value) {
          <mat-option [value]="o.value">{{ labelOf(o) }}</mat-option>
        }
      </mat-select>
    </mat-form-field>
  `,
  styles: [`:host { display: block; } .ref-field { width: 100%; }`]
})
export class RefSelectComponent implements ControlValueAccessor {
  private readonly cdr = inject(ChangeDetectorRef);

  @Input() label = '';
  @Input() required = false;
  @Input() options: RefOption[] = [];

  value = '';
  disabled = false;
  labelOf = refLabel;
  onTouched: () => void = () => {};
  private onChange: (v: string) => void = () => {};

  /** Valor legado que não está na lista: é exibido (desabilitado) até o usuário trocar. */
  get legacy(): string {
    return this.value && !this.options.some((o) => o.value === this.value) ? this.value : '';
  }

  onSelect(v: string): void {
    this.value = v ?? '';
    this.onChange(this.value);
  }

  writeValue(v: string | null): void { this.value = v ?? ''; this.cdr.markForCheck(); }
  registerOnChange(fn: (v: string) => void): void { this.onChange = fn; }
  registerOnTouched(fn: () => void): void { this.onTouched = fn; }
  setDisabledState(d: boolean): void { this.disabled = d; this.cdr.markForCheck(); }
}
