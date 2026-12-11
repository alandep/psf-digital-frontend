import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AbstractControl, FormControl, FormGroup, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';

import {
  Cliente360, Cliente360Detalhe, Clientes360HttpService, SEGMENTO_LABEL, Segmento, mensagemErroClientes,
} from '../../../services/crm/clientes-360-http.service';
import { RegulamentacoesHttpService } from '../../../services/compliance/regulamentacoes-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { AplicacaoIa, PreencherComIaComponent } from '../../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import { isValidCnpj, isValidCpf } from '../../../shared/validators/br-document.validators';

type CampoErro = { field?: string; message?: string };

const ROTULOS: Record<string, string> = {
  razaoSocial: 'Razão social', nomeFantasia: 'Nome fantasia', documento: 'CNPJ / Tax ID', pais: 'País', cidade: 'Cidade',
  endereco: 'Endereço', contatoNome: 'Contato', contatoEmail: 'E-mail', contatoTelefone: 'Telefone', website: 'Site',
};

/**
 * Novo Cliente / edição (Visão 360). País como combo do cadastro; CNPJ/CPF com máscara e dígito verificador no
 * Brasil, Tax ID nos demais; telefone com máscara no Brasil. "Preencher com IA" lê cartão CNPJ, registro comercial,
 * invoice ou proforma (OCR Gemini) e só aplica o que o usuário confirmar.
 */
@Component({
  selector: 'app-novo-cliente-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule,
    MatProgressBarModule, MatSelectModule, RefAutocompleteComponent, InputMaskDirective, PreencherComIaComponent],
  template: `
    <div class="dlg-head"><mat-icon>person_add</mat-icon><div><h2>{{ cliente ? 'Editar Cliente' : 'Novo Cliente' }}</h2>
      <p>{{ cliente ? 'Atualize os dados do cliente' : 'Cadastre um novo cliente / importador' }}</p></div>
      <button mat-icon-button (click)="ref.close()" aria-label="Fechar"><mat-icon>close</mat-icon></button></div>
    @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (!cliente) {
        <app-preencher-com-ia [enviar]="enviarOcr" [rotulos]="rotulos" (aplicado)="aplicarIa($event)"
          descricao="Envie cartão CNPJ, registro comercial, invoice ou proforma. A IA sugere os dados do cliente."></app-preencher-com-ia>
      }
      @if (erro(); as e) { <div class="form-error" role="alert"><mat-icon>error_outline</mat-icon><div>{{ e }}
        @if (errosCampos().length) { <ul>@for (m of errosCampos(); track m) { <li>{{ m }}</li> }</ul> }</div></div> }
      <form [formGroup]="form" class="grid">
        <mat-form-field appearance="outline" class="span-2"><mat-label>Razão Social</mat-label><mat-icon matPrefix>business</mat-icon>
          <input matInput formControlName="razaoSocial" required maxlength="200"><mat-error>{{ msg('razaoSocial', 'Informe a razão social.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Nome Fantasia</mat-label><mat-icon matPrefix>storefront</mat-icon>
          <input matInput formControlName="nomeFantasia" maxlength="120"></mat-form-field>
        <app-ref-autocomplete label="País" formControlName="pais" [required]="true" [options]="paises()" placeholder="Buscar país..."></app-ref-autocomplete>
        <mat-form-field appearance="outline"><mat-label>{{ rotuloDoc() }}</mat-label><mat-icon matPrefix>badge</mat-icon>
          @if (brasil()) { <input matInput appMask="cpfcnpj" formControlName="documento" required placeholder="00.000.000/0000-00"> }
          @else { <input matInput formControlName="documento" required maxlength="30" placeholder="VAT / EIN / Registro"> }
          <mat-error>{{ msg('documento', 'Informe um documento válido.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Segmento</mat-label><mat-icon matPrefix>category</mat-icon>
          <mat-select formControlName="segmento"><mat-option value="">—</mat-option>
            @for (s of segmentos; track s.value) { <mat-option [value]="s.value">{{ s.label }}</mat-option> }</mat-select></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Cidade</mat-label><input matInput formControlName="cidade" maxlength="120"></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Status</mat-label>
          <mat-select formControlName="status"><mat-option value="ATIVO">Ativo</mat-option><mat-option value="PROSPECT">Prospect</mat-option><mat-option value="INATIVO">Inativo</mat-option></mat-select></mat-form-field>
        <mat-form-field appearance="outline" class="span-2"><mat-label>Endereço</mat-label><input matInput formControlName="endereco" maxlength="300"></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Contato</mat-label><mat-icon matPrefix>person</mat-icon><input matInput formControlName="contatoNome" maxlength="120"></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>E-mail</mat-label><mat-icon matPrefix>mail</mat-icon>
          <input matInput type="email" formControlName="contatoEmail" maxlength="200"><mat-error>{{ msg('contatoEmail', 'E-mail inválido.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Telefone</mat-label><mat-icon matPrefix>call</mat-icon>
          @if (brasil()) { <input matInput appMask="telefone" formControlName="contatoTelefone" placeholder="(00) 00000-0000"> }
          @else { <input matInput formControlName="contatoTelefone" maxlength="30" placeholder="+1 305 555 0100"> }
          <mat-error>{{ msg('contatoTelefone', 'Telefone inválido.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Site</mat-label><mat-icon matPrefix>language</mat-icon>
          <input matInput formControlName="website" placeholder="https://" maxlength="200"><mat-error>{{ msg('website', 'Use http:// ou https://') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline" class="span-2"><mat-label>Observações</mat-label><textarea matInput rows="2" formControlName="observacoes" maxlength="2000"></textarea></mat-form-field>
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button (click)="ref.close()">Cancelar</button>
      <button mat-flat-button color="primary" [disabled]="salvando()" (click)="salvar()"><mat-icon>save</mat-icon> Salvar Cliente</button>
    </mat-dialog-actions>`,
  styles: [`
    .dlg-head { display: flex; align-items: center; gap: 12px; padding: 16px 24px 8px; mat-icon { color: #1565c0; } div { flex: 1; }
      h2 { margin: 0; color: #1565c0; } p { margin: 2px 0 0; color: #757575; font-size: 13px; } }
    .grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 4px 16px; padding-top: 8px; }
    .span-2 { grid-column: span 2; }
    .form-error { display: flex; gap: 8px; background: #ffebee; color: #b71c1c; padding: 10px; border-radius: 8px; margin-bottom: 8px; ul { margin: 4px 0 0; padding-left: 18px; } }
    @media (max-width: 720px) { .grid { grid-template-columns: 1fr; } .span-2 { grid-column: span 1; } }
  `],
})
export class NovoClienteDialogComponent implements OnInit {
  readonly ref = inject<MatDialogRef<NovoClienteDialogComponent, Cliente360Detalhe>>(MatDialogRef);
  readonly cliente = inject<{ cliente?: Cliente360 } | null>(MAT_DIALOG_DATA, { optional: true })?.cliente;
  private readonly svc = inject(Clientes360HttpService);
  private readonly refs = inject(RegulamentacoesHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly rotulos = ROTULOS;
  readonly enviarOcr = (f: File) => this.svc.preencherComIa(f);
  readonly segmentos = (Object.keys(SEGMENTO_LABEL) as Segmento[]).map((v) => ({ value: v, label: SEGMENTO_LABEL[v] }));
  readonly paises = signal<RefOption[]>([]);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly errosCampos = signal<string[]>([]);
  private readonly pais = signal<string>(this.cliente?.paisCodigo ?? 'BR');
  readonly brasil = computed(() => this.pais() === 'BR');
  readonly rotuloDoc = computed(() => (this.brasil() ? 'CNPJ / CPF' : 'Tax ID'));

  readonly form = new FormGroup({
    razaoSocial: new FormControl(this.cliente?.razaoSocial ?? '', { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] }),
    nomeFantasia: new FormControl(this.cliente?.nomeFantasia ?? '', { nonNullable: true }),
    pais: new FormControl(this.cliente?.paisCodigo ?? 'BR', { nonNullable: true, validators: [Validators.required] }),
    documento: new FormControl(this.cliente?.documento ?? '', { nonNullable: true, validators: [Validators.required, (c) => this.validarDoc(c)] }),
    segmento: new FormControl<string>(this.cliente?.segmento ?? '', { nonNullable: true }),
    cidade: new FormControl(this.cliente?.cidade ?? '', { nonNullable: true }),
    status: new FormControl(this.cliente?.status ?? 'ATIVO', { nonNullable: true }),
    endereco: new FormControl(this.cliente?.endereco ?? '', { nonNullable: true }),
    contatoNome: new FormControl(this.cliente?.contatoNome ?? '', { nonNullable: true }),
    contatoEmail: new FormControl(this.cliente?.contatoEmail ?? '', { nonNullable: true, validators: [Validators.email] }),
    contatoTelefone: new FormControl(this.cliente?.contatoTelefone ?? '', { nonNullable: true }),
    website: new FormControl(this.cliente?.website ?? '', { nonNullable: true, validators: [Validators.pattern(/^$|^https?:\/\/\S+$/i)] }),
    observacoes: new FormControl(this.cliente?.observacoes ?? '', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.refs.paises().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => this.paises.set(l), error: () => undefined });
    this.form.controls.pais.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((p) => {
      this.pais.set(p ?? '');
      this.form.controls.documento.updateValueAndValidity();
    });
  }

  private validarDoc(c: AbstractControl): ValidationErrors | null {
    const v = String(c.value ?? '').trim();
    if (!v) return null;
    if (this.brasil?.()) {
      const d = v.replace(/\D/g, '');
      if (d.length === 11) return isValidCpf(d) ? null : { servidor: 'CPF inválido' };
      return d.length === 14 && isValidCnpj(d) ? null : { servidor: 'CNPJ inválido' };
    }
    return /^[A-Za-z0-9][A-Za-z0-9 ./-]{2,29}$/.test(v) ? null : { servidor: 'Tax ID inválido' };
  }

  aplicarIa(a: AplicacaoIa): void {
    const ordem = [...a.sugestoes].sort((x, y) => (x.field === 'pais' ? -1 : y.field === 'pais' ? 1 : 0));
    for (const s of ordem) {
      const ctrl = this.form.get(s.field);
      if (ctrl && s.value) { ctrl.setValue(s.value); ctrl.markAsDirty(); }
    }
  }

  msg(campo: string, padrao: string): string {
    return (this.form.get(campo)?.getError('servidor') as string) ?? padrao;
  }

  salvar(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.salvando()) return;
    const v = this.form.getRawValue();
    const req = { ...v, segmento: (v.segmento || null) as Segmento | null, status: v.status as 'ATIVO', version: this.cliente?.version };
    this.salvando.set(true);
    this.erro.set(null);
    const obs = this.cliente ? this.svc.atualizar(this.cliente.id, req) : this.svc.criar(req);
    obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => { this.salvando.set(false); this.ref.close(d); },
      error: (e: Error & { errors?: unknown }) => {
        this.salvando.set(false);
        const l = Array.isArray(e.errors) ? (e.errors as CampoErro[]) : [];
        for (const it of l) { const c = it.field ? this.form.get(it.field) : null; if (c) { c.setErrors({ servidor: it.message }); c.markAsTouched(); } }
        this.errosCampos.set(l.map((i) => `${ROTULOS[i.field ?? ''] ?? i.field}: ${i.message}`));
        this.erro.set(mensagemErroClientes(e));
      },
    });
  }
}
