import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { catchError } from 'rxjs';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { aplicarErrosCampos, tratarErro } from '../../services/http-erro';
import { environment } from '../../../environments/environment';

function forte(c: AbstractControl): ValidationErrors | null {
  const v = String(c.value ?? '');
  return v.length >= 8 && /[A-Za-zÀ-ÿ]/.test(v) && /\d/.test(v) ? null : { fraca: true };
}

/** Troca de senha com confirmação da senha atual (POST /bff/conta/senha). */
@Component({
  selector: 'app-alterar-senha-dialog',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatIconModule,
    MatProgressBarModule],
  template: `
    <h2 mat-dialog-title>Alterar senha</h2>
    @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      <form [formGroup]="form" class="col">
        <mat-form-field appearance="outline"><mat-label>Senha atual</mat-label>
          <input matInput [type]="ver() ? 'text' : 'password'" formControlName="atual" autocomplete="current-password" required>
          <mat-error>{{ msg('atual', 'Informe a senha atual') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Nova senha</mat-label>
          <input matInput [type]="ver() ? 'text' : 'password'" formControlName="nova" autocomplete="new-password" maxlength="128" required>
          <button mat-icon-button matSuffix type="button" (click)="ver.set(!ver())"><mat-icon>{{ ver() ? 'visibility_off' : 'visibility' }}</mat-icon></button>
          <mat-hint>Mínimo de 8 caracteres, com letras e números</mat-hint>
          <mat-error>{{ msg('nova', 'Use ao menos 8 caracteres, com letras e números') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Confirmar nova senha</mat-label>
          <input matInput [type]="ver() ? 'text' : 'password'" formControlName="confirmacao" autocomplete="new-password" required>
          <mat-error>{{ msg('confirmacao', 'As senhas não conferem') }}</mat-error></mat-form-field>
      </form>
      @if (erros().length) { <div class="erro"><mat-icon>error_outline</mat-icon> {{ erros().join(' • ') }}</div> }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close [disabled]="salvando()">Cancelar</button>
      <button mat-raised-button color="primary" (click)="salvar()" [disabled]="salvando() || form.invalid || diferentes()">Alterar senha</button>
    </mat-dialog-actions>
  `,
  styles: [`.col { display: flex; flex-direction: column; margin-top: 8px; } .erro { display: flex; gap: 6px; align-items: center; color: #c62828; font-size: 13px; }`]
})
export class AlterarSenhaDialogComponent {
  private ref = inject(MatDialogRef<AlterarSenhaDialogComponent>);
  private http = inject(HttpClient);
  private fb = inject(FormBuilder);
  readonly salvando = signal(false);
  readonly ver = signal(false);
  readonly erros = signal<string[]>([]);
  form = this.fb.group({
    atual: ['', Validators.required],
    nova: ['', [Validators.required, forte]],
    confirmacao: ['', Validators.required]
  });

  diferentes(): boolean { return !!this.form.value.confirmacao && this.form.value.confirmacao !== this.form.value.nova; }

  msg(campo: string, padrao: string): string {
    return (this.form.get(campo)?.getError('servidor') as string) ?? padrao;
  }

  salvar(): void {
    this.salvando.set(true);
    this.erros.set([]);
    this.http.post<void>(`${environment.bffBaseUrl}/bff/conta/senha`, this.form.getRawValue())
      .pipe(catchError(tratarErro('Meu Perfil'))).subscribe({
        next: () => this.ref.close(true),
        error: (e: Error) => {
          this.salvando.set(false);
          const l = aplicarErrosCampos(this.form, e, { atual: 'Senha atual', nova: 'Nova senha', confirmacao: 'Confirmação' });
          this.erros.set(l.length ? l : [e.message]);
        }
      });
  }
}
