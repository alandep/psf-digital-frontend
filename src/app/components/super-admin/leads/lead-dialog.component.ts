import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { AplicacaoIa, PreencherComIaComponent } from '../../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import { aplicarErrosCampos } from '../../../services/http-erro';
import { CANAIS_LEAD, SaasLead, SaasLeadsHttpService, rotuloOrigem } from '../../../services/super-admin/saas-leads-http.service';

const ROTULOS: Record<string, string> = {
  nome: 'Nome', empresa: 'Empresa', email: 'E-mail', telefone: 'Telefone', cnpj: 'CNPJ', canal: 'Canal', origem: 'Origem',
  mensagem: 'Interesse', notas: 'Notas'
};

/** Novo/editar lead com "Preencher com IA" por texto (e-mail, assinatura) ou OCR (cartão de visita, cartão CNPJ). */
@Component({
  selector: 'app-lead-dialog',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule,
    MatIconModule, MatProgressBarModule, PreencherComIaComponent, InputMaskDirective],
  template: `
    <h2 mat-dialog-title>{{ data.lead ? 'Editar lead' : 'Novo lead' }}</h2>
    @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (!data.lead) {
        <app-preencher-com-ia [enviar]="enviarOcr" [descrever]="descreverTexto" [rotulos]="rotulos" (aplicado)="aplicarIa($event)"
          descricao="Envie um cartão de visita, assinatura de e-mail ou cartão CNPJ, ou cole o texto do contato."
          exemploTexto="Ex.: Ana Souza, diretora comercial da AgroExport Ltda, ana@agroexport.com, (11) 90000-0001, conheceu no evento Camaru 2026"></app-preencher-com-ia>
      }
      <form [formGroup]="form" class="grid">
        <mat-form-field appearance="outline"><mat-label>Nome</mat-label>
          <input matInput formControlName="nome" maxlength="160" required><mat-error>{{ msg('nome', 'Informe o nome') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Empresa</mat-label>
          <input matInput formControlName="empresa" maxlength="200"></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>E-mail</mat-label>
          <input matInput formControlName="email" type="email" maxlength="160" [readonly]="!!data.lead" required>
          <mat-error>{{ msg('email', 'E-mail inválido') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Telefone</mat-label>
          <input matInput formControlName="telefone" appMask="telefone" placeholder="(00) 00000-0000"></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>CNPJ</mat-label>
          <input matInput formControlName="cnpj" appMask="cnpj" placeholder="00.000.000/0000-00">
          <mat-error>{{ msg('cnpj', 'CNPJ inválido') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Canal</mat-label>
          <mat-select formControlName="canal" required>
            @for (c of canais; track c.valor) { <mat-option [value]="c.valor">{{ c.rotulo }}</mat-option> }
          </mat-select></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Origem</mat-label>
          <mat-select formControlName="origem">
            @for (o of origens; track o) { <mat-option [value]="o">{{ rotuloOrigem(o) }}</mat-option> }
          </mat-select>
          <mat-hint>Fonte de aquisição (utm_source)</mat-hint></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Campanha</mat-label>
          <input matInput formControlName="campanha" maxlength="80"></mat-form-field>
        <mat-form-field appearance="outline" class="full"><mat-label>{{ data.lead ? 'Notas internas' : 'Interesse / mensagem' }}</mat-label>
          <textarea matInput rows="3" [formControlName]="data.lead ? 'notas' : 'mensagem'" maxlength="4000"></textarea></mat-form-field>
      </form>
      @if (data.lead?.mensagem) { <p class="msg"><strong>Mensagem original:</strong> {{ data.lead?.mensagem }}</p> }
      @if (erros().length) { <div class="erro"><mat-icon>error_outline</mat-icon> {{ erros().join(' • ') }}</div> }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close [disabled]="salvando()">Cancelar</button>
      <button mat-raised-button color="primary" (click)="salvar()" [disabled]="salvando() || form.invalid">Salvar</button>
    </mat-dialog-actions>
  `,
  styles: [`.grid { display: grid; grid-template-columns: 1fr 1fr; gap: 0 12px; margin-top: 8px; } .full { grid-column: 1 / -1; }
    mat-dialog-content { min-width: min(640px, 92vw); } .msg { font-size: 13px; color: #555; }
    .erro { display: flex; gap: 6px; align-items: center; color: #c62828; font-size: 13px; }`]
})
export class LeadDialogComponent {
  data = inject<{ lead: SaasLead | null; origens: string[] }>(MAT_DIALOG_DATA);
  private ref = inject(MatDialogRef<LeadDialogComponent>);
  private http = inject(SaasLeadsHttpService);
  private fb = inject(FormBuilder);
  readonly rotulos = ROTULOS;
  readonly canais = CANAIS_LEAD;
  readonly rotuloOrigem = rotuloOrigem;
  readonly salvando = signal(false);
  readonly erros = signal<string[]>([]);
  readonly enviarOcr = (f: File) => this.http.porDocumento(f);
  readonly descreverTexto = (t: string) => this.http.porTexto(t);
  origens = Array.from(new Set(['DIRECT', 'GOOGLE', 'LINKEDIN', 'REFERRAL', 'NEWSLETTER', 'FACEBOOK', 'INSTAGRAM', 'YOUTUBE',
    ...this.data.origens, ...(this.data.lead ? [this.data.lead.origem] : [])]));
  private l = this.data.lead;
  form = this.fb.group({
    nome: [this.l?.nome ?? '', Validators.required],
    empresa: [this.l?.empresa ?? ''],
    email: [this.l?.email ?? '', [Validators.required, Validators.email]],
    telefone: [this.l?.telefone ?? ''],
    cnpj: [this.l?.cnpj ?? ''],
    canal: [this.l?.canal ?? 'HOME', Validators.required],
    origem: [this.l?.origem ?? 'DIRECT'],
    campanha: [this.l?.campanha ?? ''],
    mensagem: [this.l?.mensagem ?? ''],
    notas: [this.l?.notas ?? '']
  });

  aplicarIa(a: AplicacaoIa): void {
    for (const s of a.sugestoes) {
      const c = this.form.get(s.field);
      if (!c || !s.value) { continue; }
      if (s.field === 'origem' && !this.origens.includes(s.value)) { this.origens = [...this.origens, s.value]; }
      c.setValue(s.value);
      c.markAsDirty();
    }
  }

  msg(campo: string, padrao: string): string {
    return (this.form.get(campo)?.getError('servidor') as string) ?? padrao;
  }

  salvar(): void {
    this.salvando.set(true);
    this.erros.set([]);
    const v = this.form.getRawValue();
    this.http.salvar(this.l?.id ?? null, {
      nome: v.nome ?? '', empresa: v.empresa || null, email: v.email ?? '', telefone: v.telefone || null, cnpj: v.cnpj || null,
      canal: v.canal ?? 'HOME', origem: v.origem || null, campanha: v.campanha || null, mensagem: v.mensagem || null, notas: v.notas || null
    }).subscribe({
      next: (r) => this.ref.close(r),
      error: (e: Error) => { this.salvando.set(false); const m = aplicarErrosCampos(this.form, e, ROTULOS); this.erros.set(m.length ? m : [e.message]); }
    });
  }
}
