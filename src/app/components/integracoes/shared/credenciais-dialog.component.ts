import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { INTEGRACOES_SERVICE } from '../../../services/integracoes/integracoes-service.token';
import { SiscomexCredentialView } from '../../../services/integracoes/integracoes.types';
import { SISCOMEX_ROLE_DEFAULT } from '../../../services/integracoes/integracoes-utils';
import { apiErrorMessage } from '../../../services/finance/finance-utils';

export type CredenciaisDialogResult = 'saved' | 'removed' | undefined;

@Component({
  selector: 'app-credenciais-dialog',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatIconModule,
    MatFormFieldModule, MatInputModule, MatSelectModule, MatProgressSpinnerModule
  ],
  template: `
    <h2 mat-dialog-title>Credenciais do Portal Único Siscomex</h2>
    <mat-dialog-content>
      @if (loading) {
        <div class="center"><mat-spinner diameter="32"></mat-spinner></div>
      } @else if (confirmingRemoval) {
        <p>Remover a credencial e a sessão em cache? O Siscomex voltará ao status “Não configurado”.</p>
      } @else {
        @if (current?.configured) {
          <p class="info" role="note">
            Credencial atual: <strong>{{ current?.clientIdMasked }}</strong>
            ({{ current?.environment === 'PRODUCTION' ? 'Produção' : 'Validação' }}, perfil {{ current?.roleType }}).
            O segredo nunca é exibido; para alterar, informe Client-Id e Client-Secret novamente.
          </p>
        }
        <form [formGroup]="form" class="form" (ngSubmit)="save()" id="cred-form">
          <mat-form-field appearance="outline">
            <mat-label>Ambiente</mat-label>
            <mat-select formControlName="environment">
              <mat-option value="VALIDATION">Validação</mat-option>
              <mat-option value="PRODUCTION">Produção</mat-option>
            </mat-select>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Perfil (Role-Type)</mat-label>
            <input matInput formControlName="roleType" autocomplete="off" />
            <mat-hint>Padrão {{ roleDefault }}. Informe o perfil habilitado para a chave de acesso.</mat-hint>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Client-Id</mat-label>
            <input matInput formControlName="clientId" autocomplete="off" [placeholder]="current?.clientIdMasked || ''" />
            @if (form.controls.clientId.touched && form.controls.clientId.invalid) { <mat-error>Informe o Client-Id.</mat-error> }
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Client-Secret</mat-label>
            <input matInput formControlName="clientSecret" [type]="showSecret ? 'text' : 'password'" autocomplete="new-password" />
            <button mat-icon-button matSuffix type="button" (click)="showSecret = !showSecret"
                    [attr.aria-label]="showSecret ? 'Ocultar segredo' : 'Mostrar segredo'" [attr.aria-pressed]="showSecret">
              <mat-icon>{{ showSecret ? 'visibility_off' : 'visibility' }}</mat-icon>
            </button>
            @if (form.controls.clientSecret.touched && form.controls.clientSecret.invalid) { <mat-error>Informe o Client-Secret.</mat-error> }
          </mat-form-field>
        </form>
      }
      @if (error) { <p class="error" role="alert">{{ error }}</p> }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      @if (confirmingRemoval) {
        <button mat-button type="button" (click)="confirmingRemoval = false" [disabled]="busy">Voltar</button>
        <button mat-flat-button color="warn" type="button" (click)="remove()" [disabled]="busy">Confirmar remoção</button>
      } @else {
        @if (current?.configured) {
          <button mat-button color="warn" type="button" (click)="confirmingRemoval = true" [disabled]="busy || loading">
            <mat-icon>delete</mat-icon> Remover credencial
          </button>
        }
        <button mat-button type="button" (click)="ref.close()" [disabled]="busy">Cancelar</button>
        <button mat-flat-button color="primary" type="submit" form="cred-form" [disabled]="busy || loading || form.invalid">
          @if (busy) { <mat-spinner diameter="18"></mat-spinner> } Salvar
        </button>
      }
    </mat-dialog-actions>
  `,
  styles: [`
    .form { display: flex; flex-direction: column; gap: 4px; min-width: min(420px, 80vw); }
    .center { display: flex; justify-content: center; padding: 24px; }
    .info { background: #e3f2fd; padding: 8px 12px; border-radius: 6px; font-size: 0.9rem; }
    .error { color: #b71c1c; }
  `]
})
export class CredenciaisDialogComponent implements OnInit {
  readonly ref = inject<MatDialogRef<CredenciaisDialogComponent, CredenciaisDialogResult>>(MatDialogRef);
  private readonly api = inject(INTEGRACOES_SERVICE);
  private readonly fb = inject(FormBuilder);

  readonly roleDefault = SISCOMEX_ROLE_DEFAULT;
  current: SiscomexCredentialView | null = null;
  loading = true;
  busy = false;
  error = '';
  showSecret = false;
  confirmingRemoval = false;

  form = this.fb.nonNullable.group({
    environment: ['VALIDATION' as 'VALIDATION' | 'PRODUCTION', Validators.required],
    roleType: [SISCOMEX_ROLE_DEFAULT, [Validators.required, Validators.maxLength(40)]],
    clientId: ['', Validators.required],
    clientSecret: ['', Validators.required]
  });

  ngOnInit(): void {
    this.api.credenciais().subscribe({
      next: (c) => {
        this.current = c;
        if (c.configured) {
          this.form.patchValue({
            environment: c.environment ?? 'VALIDATION',
            roleType: c.roleType || SISCOMEX_ROLE_DEFAULT
          });
        }
        this.loading = false;
      },
      error: (err) => {
        this.error = apiErrorMessage(err, 'Não foi possível carregar a credencial atual.');
        this.loading = false;
      }
    });
  }

  save(): void {
    if (this.form.invalid || this.busy) {
      this.form.markAllAsTouched();
      return;
    }
    this.busy = true;
    this.error = '';
    const v = this.form.getRawValue();
    this.api.salvarCredenciais({
      environment: v.environment,
      roleType: v.roleType.trim().toUpperCase(),
      clientId: v.clientId.trim(),
      clientSecret: v.clientSecret
    }).subscribe({
      next: () => this.ref.close('saved'),
      error: (err) => {
        this.error = apiErrorMessage(err, 'Não foi possível salvar a credencial.');
        this.busy = false;
      }
    });
  }

  remove(): void {
    this.busy = true;
    this.error = '';
    this.api.removerCredenciais().subscribe({
      next: () => this.ref.close('removed'),
      error: (err) => {
        this.error = apiErrorMessage(err, 'Não foi possível remover a credencial.');
        this.busy = false;
      }
    });
  }
}
