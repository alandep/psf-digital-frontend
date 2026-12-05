import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { LicencasHttpService } from '../../../../services/compliance/licencas-http.service';
import { LicencaDetalhe, LicencaResumo } from '../../../../../types/licencas';

export interface MotivoLicencaDialogData {
  acao: 'suspender' | 'cancelar';
  licenca: LicencaResumo;
}

/** Pede o motivo (obrigatório) e chama POST /{id}/suspender ou /cancelar. Fecha com o `LicencaDetalhe`. */
@Component({
  selector: 'app-licenca-motivo-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatProgressBarModule],
  template: `
    <h2 mat-dialog-title>{{ titulo }} {{ data.licenca.licenseNumber }}</h2>
    <mat-dialog-content>
      @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
      <mat-form-field appearance="outline" class="campo">
        <mat-label>Motivo</mat-label>
        <textarea matInput rows="4" maxlength="500" [formControl]="motivo" required></textarea>
        @if (motivo.hasError('required')) { <mat-error>Informe o motivo.</mat-error> }
      </mat-form-field>
      @if (erro()) { <p class="erro" role="alert">{{ erro() }}</p> }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" (click)="ref.close()" [disabled]="salvando()">Voltar</button>
      <button mat-raised-button color="warn" type="button" (click)="confirmar()"
              [disabled]="motivo.invalid || salvando()">{{ titulo }}</button>
    </mat-dialog-actions>
  `,
  styles: [`.campo { width: 100%; } .erro { color: #b71c1c; }`],
})
export class LicencaMotivoDialogComponent {
  readonly data = inject<MotivoLicencaDialogData>(MAT_DIALOG_DATA);
  readonly ref = inject<MatDialogRef<LicencaMotivoDialogComponent, LicencaDetalhe>>(MatDialogRef);
  private readonly svc = inject(LicencasHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly motivo = new FormControl<string>('', {
    nonNullable: true,
    validators: [Validators.required, Validators.pattern(/\S/)],
  });

  get titulo(): string {
    return this.data.acao === 'suspender' ? 'Suspender' : 'Cancelar';
  }

  confirmar(): void {
    if (this.motivo.invalid || this.salvando()) return;
    const motivo = this.motivo.value.trim();
    this.salvando.set(true);
    this.erro.set(null);
    const chamada = this.data.acao === 'suspender'
      ? this.svc.suspender(this.data.licenca.id, motivo)
      : this.svc.cancelar(this.data.licenca.id, motivo);
    chamada.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => this.ref.close(l),
      error: (e: Error) => { this.salvando.set(false); this.erro.set(e.message); },
    });
  }
}
