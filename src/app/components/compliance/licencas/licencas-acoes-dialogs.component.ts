import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { LicencasHttpService } from '../../../services/compliance/licencas-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { parseIsoDate, toIsoDate } from '../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import { LicencaDetalhe, LicencaResumo, ValidacaoExportacao } from '../../../../types/licencas';

export interface RenovarLicencaDialogData { licenca: LicencaResumo; }

/** Pede a nova validade (aaaa-MM-dd no fio) e chama POST /{id}/renovar. Fecha com o `LicencaDetalhe` renovado. */
@Component({
  selector: 'app-renovar-licenca-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule,
    MatDatepickerModule, MatProgressBarModule,
  ],
  providers: PT_BR_DATE_PROVIDERS,
  template: `
    <h2 mat-dialog-title>Renovar licença {{ data.licenca.licenseNumber }}</h2>
    <mat-dialog-content>
      @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
      <p>Validade atual: {{ validadeAtual }}</p>
      <mat-form-field appearance="outline" class="campo">
        <mat-label>Nova validade</mat-label>
        <input matInput [matDatepicker]="picker" [formControl]="validade" [min]="minimo"
               placeholder="dd/MM/aaaa" (click)="picker.open()">
        <mat-datepicker-toggle matIconSuffix [for]="picker"></mat-datepicker-toggle>
        <mat-datepicker #picker></mat-datepicker>
        @if (validade.hasError('required')) { <mat-error>Informe a nova validade.</mat-error> }
        @if (validade.hasError('matDatepickerParse')) { <mat-error>Data inválida. Use dd/MM/aaaa.</mat-error> }
        @if (validade.hasError('matDatepickerMin')) { <mat-error>A nova validade deve ser posterior à validade atual.</mat-error> }
      </mat-form-field>
      @if (erro()) { <p class="erro" role="alert">{{ erro() }}</p> }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" (click)="ref.close()" [disabled]="salvando()">Cancelar</button>
      <button mat-raised-button color="primary" type="button" (click)="confirmar()"
              [disabled]="validade.invalid || salvando()">Renovar</button>
    </mat-dialog-actions>
  `,
  styles: [`.campo { width: 100%; } .erro { color: #b71c1c; }`],
})
export class RenovarLicencaDialogComponent {
  readonly data = inject<RenovarLicencaDialogData>(MAT_DIALOG_DATA);
  readonly ref = inject<MatDialogRef<RenovarLicencaDialogComponent, LicencaDetalhe>>(MatDialogRef);
  private readonly svc = inject(LicencasHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly validade = new FormControl<Date | null>(null, [Validators.required]);

  readonly minimo: Date | null = (() => {
    const atual = parseIsoDate(this.data.licenca.expiryDate);
    if (!atual) return null;
    const d = new Date(atual);
    d.setDate(d.getDate() + 1);
    return d;
  })();

  get validadeAtual(): string {
    const d = parseIsoDate(this.data.licenca.expiryDate);
    return d ? d.toLocaleDateString('pt-BR') : 'Sem dados';
  }

  confirmar(): void {
    const iso = toIsoDate(this.validade.value);
    if (!iso || this.validade.invalid) return;
    this.salvando.set(true);
    this.erro.set(null);
    this.svc.renovar(this.data.licenca.id, iso).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => this.ref.close(l),
      error: (e: Error) => { this.salvando.set(false); this.erro.set(e.message); },
    });
  }
}

/** Escolhe a exportação (Combo_Referencia) e chama POST /validar-exportacao. Fecha com o `ValidacaoExportacao`. */
@Component({
  selector: 'app-validar-exportacao-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatProgressBarModule, RefAutocompleteComponent],
  template: `
    <h2 mat-dialog-title>Validar Exportação</h2>
    <mat-dialog-content>
      @if (carregando() || validando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
      <app-ref-autocomplete label="Exportação" placeholder="Buscar exportação" [required]="true"
                            [options]="exportacoes()" [loading]="carregando()"
                            [formControl]="exportId"></app-ref-autocomplete>
      @if (erro()) { <p class="erro" role="alert">{{ erro() }}</p> }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" (click)="ref.close()" [disabled]="validando()">Cancelar</button>
      <button mat-raised-button color="primary" type="button" (click)="validar()"
              [disabled]="exportId.invalid || validando()">Validar</button>
    </mat-dialog-actions>
  `,
  styles: [`.erro { color: #b71c1c; }`],
})
export class ValidarExportacaoDialogComponent implements OnInit {
  readonly ref = inject<MatDialogRef<ValidarExportacaoDialogComponent, ValidacaoExportacao>>(MatDialogRef);
  private readonly svc = inject(LicencasHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly exportacoes = signal<RefOption[]>([]);
  readonly carregando = signal(true);
  readonly validando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly exportId = new FormControl<string>('', { nonNullable: true, validators: [Validators.required] });

  ngOnInit(): void {
    this.svc.exportacoes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.exportacoes.set(l); this.carregando.set(false); },
      error: (e: Error) => { this.carregando.set(false); this.erro.set(e.message); },
    });
  }

  validar(): void {
    if (this.exportId.invalid) return;
    this.validando.set(true);
    this.erro.set(null);
    this.svc.validarExportacao(this.exportId.value).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => this.ref.close(r),
      error: (e: Error) => { this.validando.set(false); this.erro.set(e.message); },
    });
  }
}
