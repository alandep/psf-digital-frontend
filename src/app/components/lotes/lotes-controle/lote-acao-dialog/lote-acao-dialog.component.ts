import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatIconModule } from '@angular/material/icon';
import { Lote } from '../../../../../types/lotes';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';

export type LoteAcao = 'bloquear' | 'desbloquear' | 'reservar' | 'exportacao';

export interface LoteAcaoDialogData {
  acao: LoteAcao;
  lote: Lote;
  paises: RefOption[];
  exportacoes: RefOption[];
}

export interface LoteAcaoResultado {
  notes?: string;
  quarentena?: boolean;
  quantity?: number;
  destination?: string;
  exportId?: string;
}

/** Diálogo curto das ações de linha do Controle de Lotes (bloquear, desbloquear, reservar, vincular exportação). */
@Component({
  selector: 'app-lote-acao-dialog',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSlideToggleModule,
    MatIconModule,
    RefAutocompleteComponent
  ],
  template: `
    <h2 mat-dialog-title>{{ titulo }} · {{ data.lote.loteNumber }}</h2>
    <mat-dialog-content>
      <form [formGroup]="form" class="acao-form">
        <ng-container *ngIf="data.acao === 'bloquear' || data.acao === 'desbloquear'">
          <mat-slide-toggle *ngIf="data.acao === 'bloquear'" formControlName="quarentena">
            Quarentena (aguardando análise)
          </mat-slide-toggle>
          <mat-form-field appearance="outline" class="full">
            <mat-label>Motivo</mat-label>
            <textarea matInput formControlName="notes" rows="3"></textarea>
            <mat-error>Informe o motivo (mínimo 5 caracteres)</mat-error>
          </mat-form-field>
        </ng-container>
        <ng-container *ngIf="data.acao === 'reservar'">
          <mat-form-field appearance="outline" class="full">
            <mat-label>Quantidade ({{ data.lote.unit }}) — disponível {{ data.lote.availableQuantity }}</mat-label>
            <input matInput type="number" formControlName="quantity" min="0" [max]="data.lote.availableQuantity">
            <mat-error>Entre 0 e {{ data.lote.availableQuantity }}</mat-error>
          </mat-form-field>
          <app-ref-autocomplete formControlName="destination" label="Destino (país)" [required]="true"
            placeholder="Buscar país" [options]="data.paises"></app-ref-autocomplete>
        </ng-container>
        <ng-container *ngIf="data.acao === 'exportacao'">
          <app-ref-autocomplete formControlName="exportId" label="Exportação" [required]="true"
            placeholder="Buscar exportação pela referência ou importador" [options]="data.exportacoes"></app-ref-autocomplete>
        </ng-container>
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-stroked-button mat-dialog-close>Cancelar</button>
      <button mat-raised-button color="primary" (click)="confirmar()">Confirmar</button>
    </mat-dialog-actions>
  `,
  styles: ['.acao-form { display: flex; flex-direction: column; gap: 12px; min-width: 360px; } .full { width: 100%; }']
})
export class LoteAcaoDialogComponent {
  readonly data: LoteAcaoDialogData = inject(MAT_DIALOG_DATA);
  private readonly ref = inject(MatDialogRef<LoteAcaoDialogComponent, LoteAcaoResultado>);
  private readonly fb = inject(FormBuilder);

  readonly form = this.fb.group({
    notes: ['', this.data.acao === 'bloquear' || this.data.acao === 'desbloquear' ? [Validators.required, Validators.minLength(5)] : []],
    quarentena: [false],
    quantity: [
      this.data.lote.availableQuantity as number | null,
      this.data.acao === 'reservar' ? [Validators.required, Validators.min(0.001), Validators.max(this.data.lote.availableQuantity)] : []
    ],
    destination: [this.data.lote.destinationCountry ?? '', this.data.acao === 'reservar' ? [Validators.required] : []],
    exportId: ['', this.data.acao === 'exportacao' ? [Validators.required] : []]
  });

  get titulo(): string {
    switch (this.data.acao) {
      case 'bloquear': return 'Bloquear lote';
      case 'desbloquear': return 'Desbloquear lote';
      case 'reservar': return 'Reservar lote';
      default: return 'Vincular à exportação';
    }
  }

  confirmar(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.ref.close({
      notes: v.notes ?? undefined,
      quarentena: !!v.quarentena,
      quantity: v.quantity === null ? undefined : Number(v.quantity),
      destination: v.destination ?? undefined,
      exportId: v.exportId ?? undefined
    });
  }
}
