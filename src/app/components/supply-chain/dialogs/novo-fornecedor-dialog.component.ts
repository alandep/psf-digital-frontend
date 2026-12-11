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
  CATEGORIA_FORNECEDOR_LABEL, CategoriaFornecedor, Fornecedor, FornecedorDetalhe, FornecedoresHttpService,
  STATUS_FORNECEDOR_LABEL, StatusFornecedor,
} from '../../../services/supply-chain/fornecedores-http.service';
import { RegulamentacoesHttpService } from '../../../services/compliance/regulamentacoes-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { aplicarErrosCampos } from '../../../services/http-erro';
import { AplicacaoIa, PreencherComIaComponent } from '../../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import { isValidCnpj, isValidCpf } from '../../../shared/validators/br-document.validators';

const ROTULOS: Record<string, string> = {
  razaoSocial: 'Razão social', nomeFantasia: 'Nome fantasia', documento: 'CNPJ / Tax ID', pais: 'País', cidade: 'Cidade',
  categoria: 'Categoria', status: 'Status', contatoNome: 'Contato', email: 'E-mail', telefone: 'Telefone', website: 'Site',
  contratosAtivos: 'Contratos ativos', observacoes: 'Observações',
};

/**
 * Novo Fornecedor / edição. País é combo do cadastro; CNPJ/CPF com máscara e dígito verificador no Brasil, Tax ID
 * nos demais; telefone com máscara no Brasil. "Preencher com IA": cartão CNPJ, contrato social ou proposta (OCR) ou texto.
 */
@Component({
  selector: 'app-novo-fornecedor-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule,
    MatProgressBarModule, MatSelectModule, RefAutocompleteComponent, InputMaskDirective, PreencherComIaComponent],
  template: `
    <div class="dlg-head"><mat-icon>add_business</mat-icon><div><h2>{{ forn ? 'Editar Fornecedor' : 'Novo Fornecedor' }}</h2>
      <p>{{ forn ? 'Atualize os dados do fornecedor' : 'Cadastre um novo fornecedor na base' }}</p></div>
      <button mat-icon-button (click)="ref.close()" aria-label="Fechar"><mat-icon>close</mat-icon></button></div>
    @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (!forn) {
        <app-preencher-com-ia [enviar]="enviarOcr" [descrever]="descreverTexto" [rotulos]="rotulos" (aplicado)="aplicarIa($event)"
          descricao="Envie cartão CNPJ, contrato social, proposta ou invoice do fornecedor, ou descreva-o em texto."
          exemploTexto="Ex.: PackTech Embalagens Ltda, CNPJ 12.345.678/0001-95, Joinville, embalagens, contato Marcos (47) 99999-0000"></app-preencher-com-ia>
      }
      @if (erro(); as e) { <div class="form-error" role="alert"><mat-icon>error_outline</mat-icon><div>{{ e }}
        @if (errosCampos().length) { <ul>@for (m of errosCampos(); track m) { <li>{{ m }}</li> }</ul> }</div></div> }
      <form [formGroup]="form" class="grid">
        <mat-form-field appearance="outline" class="span-2"><mat-label>Razão Social</mat-label><mat-icon matPrefix>business</mat-icon>
          <input matInput formControlName="razaoSocial" required maxlength="200"><mat-error>{{ msg('razaoSocial', 'Informe a razão social.') }}</mat-error></mat-form-field>
        <app-ref-autocomplete label="País" formControlName="pais" [required]="true" [options]="paises()" placeholder="Buscar país..."></app-ref-autocomplete>
        <mat-form-field appearance="outline"><mat-label>{{ brasil() ? 'CNPJ / CPF' : 'Tax ID' }}</mat-label><mat-icon matPrefix>badge</mat-icon>
          @if (brasil()) { <input matInput appMask="cpfcnpj" formControlName="documento" required placeholder="00.000.000/0000-00"> }
          @else { <input matInput formControlName="documento" required maxlength="30" placeholder="VAT / EIN / Registro"> }
          <mat-error>{{ msg('documento', 'Informe um documento válido.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Nome Fantasia</mat-label><input matInput formControlName="nomeFantasia" maxlength="120"></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Cidade</mat-label><input matInput formControlName="cidade" maxlength="120"></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Categoria</mat-label><mat-icon matPrefix>category</mat-icon>
          <mat-select formControlName="categoria" required>@for (c of categorias; track c.value) { <mat-option [value]="c.value">{{ c.label }}</mat-option> }</mat-select>
          <mat-error>Selecione a categoria.</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Status de qualificação</mat-label>
          <mat-select formControlName="status">@for (s of statuses; track s.value) { <mat-option [value]="s.value">{{ s.label }}</mat-option> }</mat-select></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Nome do Contato</mat-label><mat-icon matPrefix>person</mat-icon>
          <input matInput formControlName="contatoNome" maxlength="120"></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Email</mat-label><mat-icon matPrefix>mail</mat-icon>
          <input matInput type="email" formControlName="email" maxlength="200"><mat-error>{{ msg('email', 'E-mail inválido.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Telefone</mat-label><mat-icon matPrefix>call</mat-icon>
          @if (brasil()) { <input matInput appMask="telefone" formControlName="telefone" placeholder="(00) 00000-0000"> }
          @else { <input matInput formControlName="telefone" maxlength="30" placeholder="+86 21 5555 0000"> }
          <mat-error>{{ msg('telefone', 'Telefone inválido.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Contratos ativos</mat-label><mat-icon matPrefix>description</mat-icon>
          <input matInput type="number" min="0" step="1" formControlName="contratosAtivos"></mat-form-field>
        <mat-form-field appearance="outline" class="span-2"><mat-label>Site</mat-label><mat-icon matPrefix>language</mat-icon>
          <input matInput formControlName="website" placeholder="https://" maxlength="200"><mat-error>{{ msg('website', 'Use http:// ou https://') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline" class="span-2"><mat-label>Observações</mat-label><textarea matInput rows="2" formControlName="observacoes" maxlength="2000"></textarea></mat-form-field>
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button (click)="ref.close()">Cancelar</button>
      <button mat-flat-button color="primary" [disabled]="salvando()" (click)="salvar()"><mat-icon>save</mat-icon> Salvar Fornecedor</button>
    </mat-dialog-actions>`,
  styles: [`
    .dlg-head { display: flex; align-items: center; gap: 12px; padding: 16px 24px 8px; mat-icon { color: #e65100; } div { flex: 1; }
      h2 { margin: 0; color: #e65100; } p { margin: 2px 0 0; color: #757575; font-size: 13px; } }
    .grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 4px 16px; padding-top: 8px; align-items: start; }
    .span-2 { grid-column: span 2; }
    .form-error { display: flex; gap: 8px; background: #ffebee; color: #b71c1c; padding: 10px; border-radius: 8px; margin-bottom: 8px; ul { margin: 4px 0 0; padding-left: 18px; } }
    @media (max-width: 720px) { .grid { grid-template-columns: 1fr; } .span-2 { grid-column: span 1; } }
  `],
})
export class NovoFornecedorDialogComponent implements OnInit {
  readonly ref = inject<MatDialogRef<NovoFornecedorDialogComponent, FornecedorDetalhe>>(MatDialogRef);
  readonly forn = inject<{ fornecedor?: Fornecedor } | null>(MAT_DIALOG_DATA, { optional: true })?.fornecedor;
  private readonly svc = inject(FornecedoresHttpService);
  private readonly refs = inject(RegulamentacoesHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly rotulos = ROTULOS;
  readonly enviarOcr = (f: File) => this.svc.porDocumento(f);
  readonly descreverTexto = (t: string) => this.svc.porTexto(t);
  readonly categorias = (Object.keys(CATEGORIA_FORNECEDOR_LABEL) as CategoriaFornecedor[]).map((v) => ({ value: v, label: CATEGORIA_FORNECEDOR_LABEL[v] }));
  readonly statuses = (Object.keys(STATUS_FORNECEDOR_LABEL) as StatusFornecedor[]).map((v) => ({ value: v, label: STATUS_FORNECEDOR_LABEL[v] }));
  readonly paises = signal<RefOption[]>([]);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly errosCampos = signal<string[]>([]);
  private readonly pais = signal<string>(this.forn?.paisCodigo ?? 'BR');
  readonly brasil = computed(() => this.pais() === 'BR');

  readonly form = new FormGroup({
    razaoSocial: new FormControl(this.forn?.razaoSocial ?? '', { nonNullable: true, validators: [Validators.required, Validators.minLength(2)] }),
    pais: new FormControl(this.forn?.paisCodigo ?? 'BR', { nonNullable: true, validators: [Validators.required] }),
    documento: new FormControl(this.forn?.documento ?? '', { nonNullable: true, validators: [Validators.required, (c) => this.validarDoc(c)] }),
    nomeFantasia: new FormControl(this.forn?.nomeFantasia ?? '', { nonNullable: true }),
    cidade: new FormControl(this.forn?.cidade ?? '', { nonNullable: true }),
    categoria: new FormControl<string>(this.forn?.categoria ?? 'MATERIA_PRIMA', { nonNullable: true, validators: [Validators.required] }),
    status: new FormControl<string>(this.forn?.status ?? 'PENDENTE', { nonNullable: true }),
    contatoNome: new FormControl(this.forn?.contatoNome ?? '', { nonNullable: true }),
    email: new FormControl(this.forn?.email ?? '', { nonNullable: true, validators: [Validators.email] }),
    telefone: new FormControl(this.forn?.telefone ?? '', { nonNullable: true }),
    contratosAtivos: new FormControl<number>(this.forn?.contratosAtivos ?? 0, { nonNullable: true, validators: [Validators.min(0)] }),
    website: new FormControl(this.forn?.website ?? '', { nonNullable: true, validators: [Validators.pattern(/^$|^https?:\/\/\S+$/i)] }),
    observacoes: new FormControl(this.forn?.observacoes ?? '', { nonNullable: true }),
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
      const c = this.form.get(s.field);
      if (c && s.value) { c.setValue(s.value); c.markAsDirty(); }
    }
  }

  msg(campo: string, padrao: string): string {
    return (this.form.get(campo)?.getError('servidor') as string) ?? padrao;
  }

  salvar(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.salvando()) return;
    const v = this.form.getRawValue();
    const req = { ...v, categoria: v.categoria as CategoriaFornecedor, status: v.status as StatusFornecedor,
      contratosAtivos: Number(v.contratosAtivos) || 0, version: this.forn?.version };
    this.salvando.set(true);
    this.erro.set(null);
    const obs = this.forn ? this.svc.atualizar(this.forn.id, req) : this.svc.criar(req);
    obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => { this.salvando.set(false); this.ref.close(d); },
      error: (e: Error) => {
        this.salvando.set(false);
        this.errosCampos.set(aplicarErrosCampos(this.form, e, ROTULOS));
        this.erro.set(e.message);
      },
    });
  }
}
