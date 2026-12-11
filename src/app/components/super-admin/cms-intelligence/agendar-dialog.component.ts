import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatIconModule } from '@angular/material/icon';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import { CmsCuradoriaHttpService } from '../../../services/super-admin/cms-curadoria-http.service';

/** Agendamento de publicação: data (calendário ou digitação dd/mm/aaaa) + hora (HH:mm), fuso do navegador. */
@Component({
  selector: 'app-cms-agendar-dialog',
  standalone: true,
  imports: [CommonModule, FormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatDatepickerModule, MatIconModule],
  providers: [...PT_BR_DATE_PROVIDERS],
  template: `
    <h2 mat-dialog-title>Agendar publicação</h2>
    <mat-dialog-content>
      <p class="tit">{{ data.titulo }}</p>
      <div class="linha">
        <mat-form-field appearance="outline">
          <mat-label>Data</mat-label>
          <input matInput [matDatepicker]="dp" [(ngModel)]="data_" [min]="hoje" placeholder="dd/mm/aaaa" required>
          <mat-datepicker-toggle matIconSuffix [for]="dp"></mat-datepicker-toggle>
          <mat-datepicker #dp></mat-datepicker>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Hora</mat-label>
          <input matInput type="time" [(ngModel)]="hora" required>
        </mat-form-field>
      </div>
      <small>O conteúdo é publicado automaticamente no horário escolhido (verificação a cada minuto).</small>
      @if (erro) { <div class="erro"><mat-icon>error_outline</mat-icon> {{ erro }}</div> }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close [disabled]="salvando">Cancelar</button>
      <button mat-raised-button color="primary" (click)="salvar()" [disabled]="salvando || !data_ || !hora">Agendar</button>
    </mat-dialog-actions>
  `,
  styles: [`.linha { display: flex; gap: 12px; } .tit { font-weight: 500; }
    .erro { display: flex; gap: 6px; align-items: center; color: #c62828; margin-top: 8px; font-size: 13px; }`]
})
export class AgendarDialogComponent {
  data = inject<{ id: string; titulo: string }>(MAT_DIALOG_DATA);
  private ref = inject(MatDialogRef<AgendarDialogComponent>);
  private http = inject(CmsCuradoriaHttpService);
  hoje = new Date();
  data_: Date | null = null;
  hora = '09:00';
  salvando = false;
  erro: string | null = null;

  salvar(): void {
    const [h, m] = this.hora.split(':').map(Number);
    const d = new Date(this.data_!);
    d.setHours(h, m, 0, 0);
    if (d.getTime() < Date.now() + 5 * 60_000) { this.erro = 'Escolha um horário com ao menos 5 minutos de antecedência.'; return; }
    this.salvando = true;
    this.http.agendar(this.data.id, d.toISOString()).subscribe({
      next: () => this.ref.close(d),
      error: (e: Error) => { this.salvando = false; this.erro = e.message; }
    });
  }
}
