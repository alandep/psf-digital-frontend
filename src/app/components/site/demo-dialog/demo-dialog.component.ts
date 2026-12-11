import { Component, DestroyRef, inject } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { PublicBillingService } from '../../../services/public-billing/public-billing.service';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import { cnpjValidator, onlyDigits, telefoneValidator } from '../../../shared/validators/br-document.validators';
import { extractErrorMessage } from '../../../shared/payment/payment-errors';
import { DemoOrigin, DemoRequestBody } from '../../../../types/billing-api';

export interface DemoDialogData {
  origem: DemoOrigin;
}

/**
 * Diálogo "Agendar demonstração / Falar com vendas".
 * Abrir com: dialog.open(DemoDialogComponent, { width: '640px', panelClass: 'eip-dialog', backdropClass: 'eip-backdrop',
 *   data: { origem: 'SITE' } })
 */
@Component({
  selector: 'app-demo-dialog',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatIconModule,
    MatProgressSpinnerModule,
    InputMaskDirective
  ],
  template: `
    <div class="demo-head">
      <div class="head-glow" aria-hidden="true"></div>
      <button type="button" class="close" (click)="ref.close()" [disabled]="sending" aria-label="Fechar">
        <mat-icon>close</mat-icon>
      </button>
      <span class="head-icon"><mat-icon>event_available</mat-icon></span>
      <h2 mat-dialog-title class="title">Agendar demonstração</h2>
      <p class="subtitle">Veja o EIP funcionando com a sua operação. Um especialista em exportação apresenta a plataforma para a sua equipe.</p>
      <ul class="perks">
        <li><mat-icon>schedule</mat-icon>Retorno em até 1 dia útil</li>
        <li><mat-icon>videocam</mat-icon>Apresentação online</li>
        <li><mat-icon>money_off</mat-icon>Sem compromisso</li>
      </ul>
    </div>

    @if (sent) {
      <mat-dialog-content class="done">
        <span class="done-icon"><mat-icon>check_circle</mat-icon></span>
        <h3>Solicitação recebida!</h3>
        <p role="status">Nosso time entrará em contato em até 1 dia útil para combinar o melhor horário.</p>
      </mat-dialog-content>
      <mat-dialog-actions class="actions">
        <button type="button" class="eip-btn eip-btn--primary" (click)="ref.close(true)">Fechar</button>
      </mat-dialog-actions>
    } @else {
      <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
        <mat-dialog-content class="content">
          <div class="grid">
            <mat-form-field appearance="outline">
              <mat-label>Nome</mat-label>
              <mat-icon matPrefix>person</mat-icon>
              <input matInput formControlName="nome" autocomplete="name" />
              <mat-error>Informe seu nome</mat-error>
            </mat-form-field>

            <mat-form-field appearance="outline">
              <mat-label>E-mail corporativo</mat-label>
              <mat-icon matPrefix>mail</mat-icon>
              <input matInput type="email" formControlName="email" autocomplete="email" />
              @if (form.controls.email.hasError('required')) {
                <mat-error>Informe seu e-mail</mat-error>
              } @else {
                <mat-error>E-mail inválido</mat-error>
              }
            </mat-form-field>

            <mat-form-field appearance="outline">
              <mat-label>Telefone / WhatsApp</mat-label>
              <mat-icon matPrefix>call</mat-icon>
              <input matInput formControlName="telefone" appMask="telefone" inputmode="numeric"
                     autocomplete="tel" placeholder="(00) 00000-0000" />
              @if (form.controls.telefone.hasError('required')) {
                <mat-error>Informe seu telefone</mat-error>
              } @else {
                <mat-error>Telefone inválido</mat-error>
              }
            </mat-form-field>

            <mat-form-field appearance="outline">
              <mat-label>Empresa</mat-label>
              <mat-icon matPrefix>business</mat-icon>
              <input matInput formControlName="empresa" autocomplete="organization" />
              <mat-error>Informe o nome da empresa</mat-error>
            </mat-form-field>

            <mat-form-field appearance="outline" class="full">
              <mat-label>CNPJ (opcional)</mat-label>
              <mat-icon matPrefix>badge</mat-icon>
              <input matInput formControlName="cnpj" appMask="cnpj" inputmode="numeric" placeholder="00.000.000/0000-00" />
              <mat-error>CNPJ inválido</mat-error>
            </mat-form-field>

            <mat-form-field appearance="outline" class="full">
              <mat-label>O que você gostaria de ver? (opcional)</mat-label>
              <textarea matInput rows="3" formControlName="mensagem" maxlength="1000"
                        placeholder="Ex.: exportamos café para os EUA e queremos automatizar a documentação"></textarea>
              <mat-hint align="end">{{ form.controls.mensagem.value.length }}/1000</mat-hint>
            </mat-form-field>
          </div>

          @if (error) {
            <p class="err" role="alert"><mat-icon aria-hidden="true">error_outline</mat-icon>{{ error }}</p>
          }
          <p class="privacy"><mat-icon>lock</mat-icon>Seus dados são usados apenas para o contato comercial, conforme a
            <a href="/legal/privacidade" target="_blank" rel="noopener">Política de Privacidade</a>.</p>
        </mat-dialog-content>
        <mat-dialog-actions class="actions">
          <button type="button" class="eip-btn eip-btn--text" (click)="ref.close()" [disabled]="sending">Cancelar</button>
          <button type="submit" class="eip-btn eip-btn--primary" [disabled]="sending">
            @if (sending) {
              <mat-spinner diameter="18" class="spin"></mat-spinner>
              Enviando...
            } @else {
              Solicitar demonstração <mat-icon>arrow_forward</mat-icon>
            }
          </button>
        </mat-dialog-actions>
      </form>
    }
  `,
  styles: [
    `
      :host { display: block; font-family: var(--eip-font); }
      .demo-head { position: relative; overflow: hidden; padding: 28px 32px 24px; background: var(--eip-grad-hero); color: #fff; }
      .head-glow { position: absolute; right: -120px; top: -140px; width: 360px; height: 360px; border-radius: 50%;
        background: radial-gradient(closest-side, rgba(56, 189, 248, .35), transparent 70%); pointer-events: none; }
      .close { position: absolute; top: 14px; right: 14px; width: 36px; height: 36px; border-radius: 10px; border: 0; cursor: pointer;
        display: flex; align-items: center; justify-content: center; background: rgba(255, 255, 255, .1); color: #fff; }
      .close:hover { background: rgba(255, 255, 255, .2); }
      .head-icon { position: relative; display: inline-flex; align-items: center; justify-content: center; width: 48px; height: 48px;
        border-radius: 14px; background: rgba(56, 189, 248, .16); border: 1px solid rgba(125, 211, 252, .35); color: var(--eip-cyan-300); }
      .title.mat-mdc-dialog-title { position: relative; margin: 16px 0 6px; padding: 0; color: #fff !important;
        font: 800 1.5rem/1.2 var(--eip-font) !important; letter-spacing: -0.02em; }
      .title.mat-mdc-dialog-title::before { display: none; }
      .subtitle { position: relative; margin: 0 0 16px; max-width: 520px; color: rgba(226, 236, 252, .85); font-size: .95rem; line-height: 1.55; }
      .perks { position: relative; list-style: none; padding: 0; margin: 0; display: flex; flex-wrap: wrap; gap: 8px; }
      .perks li { display: inline-flex; align-items: center; gap: 6px; padding: 6px 10px; border-radius: 999px; font-size: .78rem; font-weight: 600;
        background: rgba(255, 255, 255, .08); border: 1px solid rgba(125, 211, 252, .22); color: #e6f0ff; }
      .perks mat-icon { font-size: 16px; width: 16px; height: 16px; color: var(--eip-cyan-300); }

      .content.mat-mdc-dialog-content { padding: 24px 32px 4px !important; max-height: 60vh; }
      .grid { display: grid; grid-template-columns: 1fr 1fr; column-gap: 16px; row-gap: 4px; }
      .grid .full { grid-column: 1 / -1; }
      .grid mat-icon[matPrefix] { margin: 0 4px 0 12px; color: #8a9bb5; font-size: 20px; width: 20px; height: 20px; }
      .err { display: flex; gap: 6px; align-items: center; margin: 4px 0 0; color: #b3261e; font-size: .9rem; }
      .privacy { display: flex; align-items: center; gap: 6px; margin: 4px 0 8px; font-size: .78rem; color: var(--eip-muted); }
      .privacy mat-icon { font-size: 16px; width: 16px; height: 16px; }
      .privacy a { color: var(--eip-blue-600); }
      .actions.mat-mdc-dialog-actions { display: flex; justify-content: flex-end; gap: 8px; padding: 16px 32px 24px !important;
        border-top: 1px solid var(--eip-line); }
      .spin { display: inline-block; margin-right: 4px; }
      ::ng-deep .eip-btn--primary .spin circle { stroke: #fff !important; }

      .done.mat-mdc-dialog-content { padding: 36px 32px 16px !important; text-align: center; }
      .done-icon { display: inline-flex; align-items: center; justify-content: center; width: 64px; height: 64px; border-radius: 50%;
        background: #dcfce7; color: var(--eip-success); }
      .done-icon mat-icon { font-size: 36px; width: 36px; height: 36px; }
      .done h3 { margin: 16px 0 6px; font-size: 1.25rem; font-weight: 800; color: var(--eip-ink); }
      .done p { margin: 0 auto; max-width: 420px; color: var(--eip-muted); line-height: 1.55; }

      @media (max-width: 600px) {
        .grid { grid-template-columns: 1fr; }
        .demo-head { padding: 24px 20px 20px; }
        .content.mat-mdc-dialog-content { padding: 20px 20px 4px !important; }
        .actions.mat-mdc-dialog-actions { padding: 14px 20px 20px !important; }
      }
    `
  ]
})
export class DemoDialogComponent {
  readonly ref = inject<MatDialogRef<DemoDialogComponent, boolean>>(MatDialogRef);
  private readonly data = inject<DemoDialogData | null>(MAT_DIALOG_DATA, { optional: true });
  private readonly billing = inject(PublicBillingService);
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);

  sending = false;
  sent = false;
  error = '';

  readonly form = this.fb.nonNullable.group({
    nome: ['', Validators.required],
    email: ['', [Validators.required, Validators.email]],
    telefone: ['', [Validators.required, telefoneValidator()]],
    empresa: ['', Validators.required],
    cnpj: ['', cnpjValidator()],
    mensagem: ['']
  });

  submit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const body: DemoRequestBody = {
      nome: v.nome.trim(),
      email: v.email.trim(),
      telefone: onlyDigits(v.telefone),
      empresa: v.empresa.trim(),
      cnpj: v.cnpj ? onlyDigits(v.cnpj) : undefined,
      mensagem: v.mensagem.trim() || undefined,
      origem: this.data?.origem ?? 'SITE'
    };
    this.sending = true;
    this.error = '';
    this.billing
      .requestDemo(body)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.sending = false;
          this.sent = true;
        },
        error: (err: unknown) => {
          this.sending = false;
          this.error = extractErrorMessage(err, 'Não foi possível enviar sua solicitação. Tente novamente em instantes.');
        }
      });
  }
}
