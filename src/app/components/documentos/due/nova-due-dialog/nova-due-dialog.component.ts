import { Component, OnInit, inject } from '@angular/core';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatRadioModule } from '@angular/material/radio';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { EXPORTACAO_SERVICE } from '../../../../services/exportacao/exportacao-service.token';
import { Exportacao } from '../../../../../types/exportacao';
import { apiErrorMessage } from '../../../../services/finance/finance-utils';

export interface NovaDueResult {
  /** Ausente = DU-E vazia. */
  exportId?: string;
}

@Component({
  selector: 'app-nova-due-dialog',
  standalone: true,
  imports: [FormsModule, MatDialogModule, MatButtonModule, MatRadioModule, MatFormFieldModule, MatSelectModule, MatProgressBarModule],
  template: `
    <h2 mat-dialog-title>Nova DU-E</h2>
    <mat-dialog-content>
      <mat-radio-group [(ngModel)]="origem" aria-label="Origem da DU-E" class="origem-group">
        <mat-radio-button value="vazia">Criar DU-E vazia (rascunho)</mat-radio-button>
        <mat-radio-button value="exportacao">Pré-preencher a partir de uma exportação</mat-radio-button>
      </mat-radio-group>

      @if (origem === 'exportacao') {
        @if (carregando) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
        @if (erro) { <p class="erro" role="alert">{{ erro }}</p> }
        @if (!carregando && !erro && exportacoes.length === 0) {
          <p>Nenhuma exportação cadastrada.</p>
        }
        @if (exportacoes.length > 0) {
          <mat-form-field appearance="outline" class="full">
            <mat-label>Exportação</mat-label>
            <mat-select [(ngModel)]="exportId" required>
              @for (e of exportacoes; track e.export_id) {
                <mat-option [value]="e.export_id">
                  {{ e.export_number }} — {{ e.product_name }} → {{ e.importer_name }}
                </mat-option>
              }
            </mat-select>
          </mat-form-field>
        }
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close>Cancelar</button>
      <button mat-raised-button color="primary" [disabled]="origem === 'exportacao' && !exportId" (click)="confirmar()">
        Criar
      </button>
    </mat-dialog-actions>
  `,
  styles: [`
    .origem-group { display: flex; flex-direction: column; gap: 8px; margin-bottom: 12px; }
    .full { width: 100%; min-width: 280px; }
    .erro { color: #c62828; }
  `]
})
export class NovaDueDialogComponent implements OnInit {
  private readonly exportacaoService = inject(EXPORTACAO_SERVICE);
  private readonly dialogRef = inject(MatDialogRef<NovaDueDialogComponent, NovaDueResult>);

  origem: 'vazia' | 'exportacao' = 'vazia';
  exportId = '';
  exportacoes: Exportacao[] = [];
  carregando = false;
  erro = '';

  ngOnInit(): void {
    this.carregando = true;
    this.exportacaoService.getExportacoes().subscribe({
      next: (lista) => { this.exportacoes = lista ?? []; this.carregando = false; },
      error: (err) => { this.erro = apiErrorMessage(err, 'Erro ao carregar exportações'); this.carregando = false; }
    });
  }

  confirmar(): void {
    this.dialogRef.close(this.origem === 'exportacao' ? { exportId: this.exportId } : {});
  }
}
