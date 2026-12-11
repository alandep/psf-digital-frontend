import { Component, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';

/** Motivo obrigatório ao marcar um lead como Perdido. */
@Component({
  selector: 'app-motivo-perda-dialog',
  standalone: true,
  imports: [FormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule],
  template: `
    <h2 mat-dialog-title>Marcar como perdido</h2>
    <mat-dialog-content>
      <p>Lead: <strong>{{ nome }}</strong></p>
      <mat-form-field appearance="outline" class="full"><mat-label>Motivo</mat-label>
        <mat-select [(ngModel)]="motivo">
          @for (m of motivos; track m) { <mat-option [value]="m">{{ m }}</mat-option> }
        </mat-select></mat-form-field>
      @if (motivo === 'Outro') {
        <mat-form-field appearance="outline" class="full"><mat-label>Descreva</mat-label>
          <input matInput [(ngModel)]="outro" maxlength="300"></mat-form-field>
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close>Cancelar</button>
      <button mat-raised-button color="warn" [mat-dialog-close]="final()" [disabled]="!final()">Confirmar</button>
    </mat-dialog-actions>
  `,
  styles: [`.full { width: 100%; }`]
})
export class MotivoPerdaDialogComponent {
  nome = inject<string>(MAT_DIALOG_DATA);
  motivos = ['Preço', 'Escolheu concorrente', 'Sem orçamento no momento', 'Sem resposta', 'Não exporta / fora do perfil', 'Outro'];
  motivo = '';
  outro = '';
  final(): string { return this.motivo === 'Outro' ? this.outro.trim() : this.motivo; }
}
