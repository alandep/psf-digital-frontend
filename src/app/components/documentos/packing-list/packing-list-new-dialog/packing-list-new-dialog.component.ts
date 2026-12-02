import { ChangeDetectorRef, Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatRadioModule } from '@angular/material/radio';
import { MatProgressBarModule } from '@angular/material/progress-bar';

import { PACKING_LISTS_SERVICE } from '../../../../services/packing-lists/packing-lists-service.token';
import { INVOICES_SERVICE } from '../../../../services/invoices/invoices-service.token';
import { apiErrorMessage } from '../../../../services/finance/finance-utils';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { PackingList } from '../../../../../types/packing-list';

/** Cria a packing list vazia ou a partir de uma invoice. Fecha com a PackingList criada. */
@Component({
  selector: 'app-packing-list-new-dialog',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatIconModule, MatRadioModule,
    MatProgressBarModule, RefAutocompleteComponent],
  template: `
    <h2 mat-dialog-title>Nova Packing List</h2>
    <mat-progress-bar *ngIf="loading || saving" mode="indeterminate"></mat-progress-bar>
    <mat-dialog-content class="body">
      <div class="error-banner" *ngIf="error"><mat-icon>error_outline</mat-icon><span>{{ error }}</span></div>
      <form [formGroup]="form">
        <mat-radio-group formControlName="origem" class="radios">
          <mat-radio-button value="VAZIA">Packing list em branco</mat-radio-button>
          <mat-radio-button value="INVOICE">A partir de uma invoice</mat-radio-button>
        </mat-radio-group>
        <app-ref-autocomplete *ngIf="form.value.origem === 'INVOICE'" label="Invoice" formControlName="invoiceId"
                              [options]="invoices" [loading]="loading" [required]="true"
                              placeholder="Buscar invoice..."></app-ref-autocomplete>
        <p class="hint" *ngIf="form.value.origem === 'INVOICE'">
          Cabeçalho, comprador, portos e itens são preenchidos a partir da invoice. Os volumes ficam a preencher.
        </p>
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" (click)="dialogRef.close()" [disabled]="saving">Cancelar</button>
      <button mat-raised-button color="primary" type="button" (click)="criar()" [disabled]="saving || !valido">
        <mat-icon>add</mat-icon> Criar
      </button>
    </mat-dialog-actions>
  `,
  styles: [`
    .body { min-width: min(480px, 90vw); padding-top: 8px; }
    .radios { display: flex; flex-direction: column; gap: 8px; margin-bottom: 16px; }
    .hint { color: #757575; font-size: 12px; }
    .error-banner { display: flex; align-items: center; gap: 8px; padding: 8px 12px; margin-bottom: 8px;
      background: #fdecea; color: #b71c1c; border-radius: 4px; }
  `]
})
export class PackingListNewDialogComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly svc = inject(PACKING_LISTS_SERVICE);
  private readonly invoiceSvc = inject(INVOICES_SERVICE);
  readonly dialogRef = inject(MatDialogRef<PackingListNewDialogComponent, PackingList>);

  invoices: RefOption[] = [];
  loading = true;
  saving = false;
  error = '';

  form = this.fb.nonNullable.group({ origem: 'VAZIA' as 'VAZIA' | 'INVOICE', invoiceId: '' });

  get valido(): boolean {
    const v = this.form.getRawValue();
    return v.origem === 'VAZIA' || !!v.invoiceId;
  }

  ngOnInit(): void {
    this.invoiceSvc.listar().subscribe({
      next: (list) => {
        this.invoices = list.map((i) => ({ value: i.id, nome: i.invoiceNumber, codigo: i.buyerName || null }));
        this.loading = false;
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.error = apiErrorMessage(err, 'Não foi possível carregar as invoices.');
        this.loading = false;
        this.cdr.markForCheck();
      }
    });
  }

  criar(): void {
    if (!this.valido || this.saving) return;
    const v = this.form.getRawValue();
    this.saving = true;
    this.error = '';
    const req$ = v.origem === 'INVOICE' ? this.svc.criarDaInvoice(v.invoiceId) : this.svc.criar();
    req$.subscribe({
      next: (pl) => { this.saving = false; this.dialogRef.close(pl); },
      error: (err) => {
        this.saving = false;
        this.error = apiErrorMessage(err, 'Erro ao criar a packing list.');
        this.cdr.markForCheck();
      }
    });
  }
}
