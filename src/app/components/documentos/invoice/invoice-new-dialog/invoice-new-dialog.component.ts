import { ChangeDetectorRef, Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatRadioModule } from '@angular/material/radio';
import { MatProgressBarModule } from '@angular/material/progress-bar';

import { INVOICES_SERVICE } from '../../../../services/invoices/invoices-service.token';
import { EXPORTACAO_SERVICE } from '../../../../services/exportacao/exportacao-service.token';
import { apiErrorMessage } from '../../../../services/finance/finance-utils';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { Invoice } from '../../../../../types/invoice';

/** Cria a invoice vazia ou pré-preenchida a partir de uma exportação. Fecha com a Invoice criada. */
@Component({
  selector: 'app-invoice-new-dialog',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatIconModule, MatRadioModule,
    MatProgressBarModule, RefAutocompleteComponent],
  template: `
    <h2 mat-dialog-title>Nova Invoice</h2>
    <mat-progress-bar *ngIf="loading || saving" mode="indeterminate"></mat-progress-bar>
    <mat-dialog-content class="body">
      <div class="error-banner" *ngIf="error"><mat-icon>error_outline</mat-icon><span>{{ error }}</span></div>
      <form [formGroup]="form">
        <mat-radio-group formControlName="origem" class="radios">
          <mat-radio-button value="VAZIA">Invoice em branco</mat-radio-button>
          <mat-radio-button value="EXPORTACAO">A partir de uma exportação</mat-radio-button>
        </mat-radio-group>
        <app-ref-autocomplete *ngIf="form.value.origem === 'EXPORTACAO'" label="Exportação" formControlName="exportId"
                              [options]="exportacoes" [loading]="loading" [required]="true"
                              placeholder="Buscar exportação..."></app-ref-autocomplete>
        <p class="hint" *ngIf="form.value.origem === 'EXPORTACAO'">
          Comprador, país, incoterm, moeda e itens são preenchidos a partir da exportação.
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
export class InvoiceNewDialogComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly svc = inject(INVOICES_SERVICE);
  private readonly exportacaoSvc = inject(EXPORTACAO_SERVICE);
  readonly dialogRef = inject(MatDialogRef<InvoiceNewDialogComponent, Invoice>);

  exportacoes: RefOption[] = [];
  loading = true;
  saving = false;
  error = '';

  form = this.fb.nonNullable.group({ origem: 'VAZIA' as 'VAZIA' | 'EXPORTACAO', exportId: '' });

  get valido(): boolean {
    const v = this.form.getRawValue();
    return v.origem === 'VAZIA' || !!v.exportId;
  }

  ngOnInit(): void {
    this.exportacaoSvc.getExportacoes().subscribe({
      next: (list: any[]) => {
        this.exportacoes = list.map((e: any) => ({
          value: e.export_id, nome: e.export_number || e.export_id, codigo: e.importer_name || null
        }));
        this.loading = false;
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.error = apiErrorMessage(err, 'Não foi possível carregar as exportações.');
        this.loading = false;
      }
    });
  }

  criar(): void {
    if (!this.valido || this.saving) return;
    const v = this.form.getRawValue();
    this.saving = true;
    this.error = '';
    const req$ = v.origem === 'EXPORTACAO' ? this.svc.criarDaExportacao(v.exportId) : this.svc.criar();
    req$.subscribe({
      next: (inv) => { this.saving = false; this.dialogRef.close(inv); },
      error: (err) => { this.saving = false; this.error = apiErrorMessage(err, 'Erro ao criar a invoice.'); }
    });
  }
}
