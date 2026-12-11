import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogRef, MatDialogModule } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { OpcaoPerfil } from '../../../../services/admin/perfis-acesso-http.service';
import { AdminUsuarioHttpService } from '../../../../services/admin-usuario/admin-usuario-http.service';

export interface ConvidarData {
  perfis: OpcaoPerfil[];
  /** Texto da franquia de usuários (ex.: "Usuários ilimitados" ou "3 de 5 usuários"). */
  franquia: string;
  ilimitado: boolean;
}

/** Convite real: POST /bff/admin/usuarios/convites (cria o usuário pendente e envia o e-mail de ativação). */
@Component({
  selector: 'app-convidar-dialog',
  standalone: true,
  imports: [
    CommonModule, FormsModule, MatDialogModule, MatButtonModule, MatIconModule, MatFormFieldModule, MatInputModule,
    MatSelectModule, MatProgressBarModule
  ],
  template: `
    <div class="convidar-dialog">
      <div class="conv-header">
        <mat-icon>group_add</mat-icon>
        <h2>Convidar usuário</h2>
      </div>
      @if (saving) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
      <div class="conv-body">
        <div class="free-badge" [class.limitado]="!data.ilimitado">
          <mat-icon>{{ data.ilimitado ? 'check_circle' : 'info' }}</mat-icon> {{ data.franquia }}
        </div>
        <mat-form-field appearance="outline" class="full">
          <mat-label>E-mail</mat-label>
          <input matInput [(ngModel)]="email" type="email" maxlength="160" placeholder="usuario@empresa.com.br" required>
        </mat-form-field>
        <mat-form-field appearance="outline" class="full">
          <mat-label>Nome (opcional)</mat-label>
          <input matInput [(ngModel)]="nome" maxlength="120" placeholder="Se vazio, usamos o nome do e-mail">
        </mat-form-field>
        <mat-form-field appearance="outline" class="full">
          <mat-label>Perfil</mat-label>
          <mat-select [(ngModel)]="perfil" required>
            @for (p of data.perfis; track p.valor) {
              <mat-option [value]="p.valor">{{ p.nome }}{{ p.sistema ? '' : ' (personalizado)' }}</mat-option>
            }
          </mat-select>
          <mat-hint>Defina as permissões em Administração &gt; Perfis de Acesso</mat-hint>
        </mat-form-field>
        @if (erro) { <div class="conv-erro"><mat-icon>error_outline</mat-icon> {{ erro }}</div> }
      </div>
      <div class="conv-actions">
        <button mat-button (click)="dialogRef.close()" [disabled]="saving">Cancelar</button>
        <button mat-raised-button color="primary" [disabled]="!isValid() || saving" (click)="confirm()">
          <mat-icon>send</mat-icon> Enviar convite
        </button>
      </div>
    </div>
  `,
  styleUrls: ['./convidar-dialog.component.scss']
})
export class ConvidarDialogComponent {
  dialogRef = inject(MatDialogRef<ConvidarDialogComponent>);
  data = inject<ConvidarData>(MAT_DIALOG_DATA);
  private usuarios = inject(AdminUsuarioHttpService);
  email = '';
  nome = '';
  perfil = 'ANALISTA';
  saving = false;
  erro: string | null = null;

  isValid(): boolean {
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(this.email.trim()) && !!this.perfil;
  }

  confirm(): void {
    this.saving = true;
    this.erro = null;
    this.usuarios.convidar(this.email.trim(), this.nome.trim(), this.perfil).subscribe({
      next: (u) => { this.saving = false; this.dialogRef.close(u); },
      error: (e: Error) => { this.saving = false; this.erro = e.message; }
    });
  }
}
