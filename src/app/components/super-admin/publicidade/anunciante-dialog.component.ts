import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { AplicacaoIa, PreencherComIaComponent } from '../../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import { aplicarErrosCampos } from '../../../services/http-erro';
import { Anunciante, PublicidadeHttpService } from '../../../services/super-admin/publicidade-http.service';

const ROTULOS: Record<string, string> = {
  razaoSocial: 'Razão social', nomeFantasia: 'Nome do anunciante', cnpj: 'CNPJ', site: 'Site', contatoNome: 'Contato',
  contatoEmail: 'E-mail do contato', contatoTelefone: 'Telefone do contato'
};

/** Cadastro de anunciante com CNPJ validado e "Preencher com IA" pelo cartão CNPJ (OCR Gemini). */
@Component({
  selector: 'app-anunciante-dialog',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatIconModule,
    MatProgressBarModule, PreencherComIaComponent, InputMaskDirective],
  template: `
    <h2 mat-dialog-title>{{ data ? 'Editar anunciante' : 'Novo anunciante' }}</h2>
    @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (!data) {
        <app-preencher-com-ia [enviar]="enviarOcr" [rotulos]="rotulos"
          descricao="Envie o cartão CNPJ ou um material do anunciante (PDF, PNG ou JPEG). A IA sugere os campos."
          (aplicado)="aplicarIa($event)"></app-preencher-com-ia>
      }
      <form [formGroup]="form" class="grid">
        <mat-form-field appearance="outline"><mat-label>Nome do anunciante</mat-label>
          <input matInput formControlName="nomeFantasia" maxlength="120" required>
          <mat-error>{{ msg('nomeFantasia', 'Informe o nome') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>CNPJ</mat-label>
          <input matInput formControlName="cnpj" appMask="cnpj" placeholder="00.000.000/0000-00" required>
          <mat-error>{{ msg('cnpj', 'Informe um CNPJ válido') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline" class="full"><mat-label>Razão social</mat-label>
          <input matInput formControlName="razaoSocial" maxlength="200"></mat-form-field>
        <mat-form-field appearance="outline" class="full"><mat-label>Site</mat-label>
          <input matInput formControlName="site" maxlength="300" placeholder="https://">
          <mat-error>{{ msg('site', 'URL inválida') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Contato</mat-label>
          <input matInput formControlName="contatoNome" maxlength="120"></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Telefone do contato</mat-label>
          <input matInput formControlName="contatoTelefone" appMask="telefone" placeholder="(00) 00000-0000">
          <mat-error>{{ msg('contatoTelefone', 'Telefone inválido') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline" class="full"><mat-label>E-mail do contato</mat-label>
          <input matInput formControlName="contatoEmail" type="email" maxlength="160">
          <mat-error>{{ msg('contatoEmail', 'E-mail inválido') }}</mat-error></mat-form-field>
      </form>
      @if (erros().length) { <div class="erro"><mat-icon>error_outline</mat-icon> {{ erros().join(' • ') }}</div> }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close [disabled]="salvando()">Cancelar</button>
      <button mat-raised-button color="primary" (click)="salvar()" [disabled]="salvando() || form.invalid">Salvar</button>
    </mat-dialog-actions>
  `,
  styles: [`.grid { display: grid; grid-template-columns: 1fr 1fr; gap: 0 12px; margin-top: 8px; } .full { grid-column: 1 / -1; }
    .erro { display: flex; gap: 6px; align-items: center; color: #c62828; font-size: 13px; }
    mat-dialog-content { min-width: min(620px, 90vw); }`]
})
export class AnuncianteDialogComponent {
  data = inject<Anunciante | null>(MAT_DIALOG_DATA);
  private ref = inject(MatDialogRef<AnuncianteDialogComponent>);
  private http = inject(PublicidadeHttpService);
  private fb = inject(FormBuilder);
  readonly rotulos = ROTULOS;
  readonly salvando = signal(false);
  readonly erros = signal<string[]>([]);
  readonly enviarOcr = (f: File) => this.http.ocrAnunciante(f);
  form = this.fb.group({
    nomeFantasia: [this.data?.nomeFantasia ?? '', [Validators.required, Validators.maxLength(120)]],
    cnpj: [this.data?.cnpj ?? '', Validators.required],
    razaoSocial: [this.data?.razaoSocial ?? ''],
    site: [this.data?.site ?? ''],
    contatoNome: [this.data?.contatoNome ?? ''],
    contatoTelefone: [this.data?.contatoTelefone ?? ''],
    contatoEmail: [this.data?.contatoEmail ?? '', Validators.email]
  });

  aplicarIa(a: AplicacaoIa): void {
    for (const s of a.sugestoes) {
      const c = this.form.get(s.field);
      if (c && s.value) { c.setValue(s.value); c.markAsDirty(); }
    }
  }

  msg(campo: string, padrao: string): string {
    return (this.form.get(campo)?.getError('servidor') as string) ?? padrao;
  }

  salvar(): void {
    this.salvando.set(true);
    this.erros.set([]);
    const v = this.form.getRawValue();
    this.http.salvarAnunciante(this.data?.id ?? null, {
      nomeFantasia: v.nomeFantasia ?? '', cnpj: v.cnpj ?? '', razaoSocial: v.razaoSocial || null, site: v.site || null,
      contatoNome: v.contatoNome || null, contatoTelefone: v.contatoTelefone || null, contatoEmail: v.contatoEmail || null
    }).subscribe({
      next: (a) => this.ref.close(a),
      error: (e: Error) => { this.salvando.set(false); const l = aplicarErrosCampos(this.form, e, ROTULOS); this.erros.set(l.length ? l : [e.message]); }
    });
  }
}
