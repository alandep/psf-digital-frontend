import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';

import { ClienteOpcao, Contato, ContatosHttpService } from '../../../services/crm/contatos-http.service';
import { aplicarErrosCampos } from '../../../services/http-erro';
import { AplicacaoIa, PreencherComIaComponent } from '../../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';

const ROTULOS: Record<string, string> = {
  clienteId: 'Cliente', nome: 'Nome', email: 'E-mail', telefone: 'Telefone', cargo: 'Cargo', departamento: 'Departamento',
  observacoes: 'Observações', status: 'Status',
};

/**
 * Novo Contato / edição. Cliente é combo do cadastro de clientes (nunca digitado); telefone com máscara brasileira
 * quando o cliente é do Brasil. "Preencher com IA" lê cartão de visita/assinatura (OCR) ou uma descrição em texto.
 */
@Component({
  selector: 'app-novo-contato-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatCheckboxModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatProgressBarModule, MatSelectModule, RefAutocompleteComponent, InputMaskDirective, PreencherComIaComponent],
  template: `
    <div class="dlg-head"><mat-icon>person_add</mat-icon><div><h2>{{ contato ? 'Editar Contato' : 'Novo Contato' }}</h2>
      <p>Contato vinculado a um cliente do cadastro</p></div>
      <button mat-icon-button (click)="ref.close()" aria-label="Fechar"><mat-icon>close</mat-icon></button></div>
    @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (!contato) {
        <app-preencher-com-ia [enviar]="enviarOcr" [descrever]="descreverTexto" [rotulos]="rotulos" (aplicado)="aplicarIa($event)"
          descricao="Envie um cartão de visita ou assinatura de e-mail, ou descreva o contato em texto."
          exemploTexto="Ex.: Ana Costa, VP Comercial da Bunge, ana.costa@bunge.com, +55 11 98543-2109"></app-preencher-com-ia>
      }
      @if (erro(); as e) { <div class="form-error" role="alert"><mat-icon>error_outline</mat-icon><div>{{ e }}
        @if (errosCampos().length) { <ul>@for (m of errosCampos(); track m) { <li>{{ m }}</li> }</ul> }</div></div> }
      <form [formGroup]="form" class="grid">
        <div class="span-2"><app-ref-autocomplete label="Cliente" formControlName="clienteId" [required]="true" [options]="clientes()"
          [loading]="carregando()" placeholder="Buscar cliente..."></app-ref-autocomplete></div>
        <mat-form-field appearance="outline" class="span-2"><mat-label>Nome</mat-label><mat-icon matPrefix>person</mat-icon>
          <input matInput formControlName="nome" required maxlength="120"><mat-error>{{ msg('nome', 'Informe o nome.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>E-mail</mat-label><mat-icon matPrefix>mail</mat-icon>
          <input matInput type="email" formControlName="email" maxlength="200"><mat-error>{{ msg('email', 'E-mail inválido.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Telefone</mat-label><mat-icon matPrefix>call</mat-icon>
          @if (brasil()) { <input matInput appMask="telefone" formControlName="telefone" placeholder="(00) 00000-0000"> }
          @else { <input matInput formControlName="telefone" maxlength="30" placeholder="+86 10 8888 9999"> }
          <mat-error>{{ msg('telefone', 'Telefone inválido.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Cargo</mat-label><mat-icon matPrefix>work</mat-icon>
          <input matInput formControlName="cargo" maxlength="120"></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Departamento</mat-label><mat-icon matPrefix>apartment</mat-icon>
          <input matInput formControlName="departamento" maxlength="120"></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Status</mat-label>
          <mat-select formControlName="status"><mat-option value="ATIVO">Ativo</mat-option><mat-option value="INATIVO">Inativo</mat-option></mat-select></mat-form-field>
        <mat-checkbox formControlName="principal" class="chk">Contato principal do cliente</mat-checkbox>
        <mat-form-field appearance="outline" class="span-2"><mat-label>Observações</mat-label>
          <textarea matInput rows="2" formControlName="observacoes" maxlength="2000"></textarea></mat-form-field>
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button (click)="ref.close()">Cancelar</button>
      <button mat-flat-button color="primary" [disabled]="salvando()" (click)="salvar()"><mat-icon>save</mat-icon> Salvar Contato</button>
    </mat-dialog-actions>`,
  styles: [`
    .dlg-head { display: flex; align-items: center; gap: 12px; padding: 16px 24px 8px; mat-icon { color: #1565c0; } div { flex: 1; }
      h2 { margin: 0; color: #1565c0; } p { margin: 2px 0 0; color: #757575; font-size: 13px; } }
    .grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 4px 16px; padding-top: 8px; align-items: start; }
    .span-2 { grid-column: span 2; } .chk { margin-top: 14px; }
    .form-error { display: flex; gap: 8px; background: #ffebee; color: #b71c1c; padding: 10px; border-radius: 8px; margin-bottom: 8px; ul { margin: 4px 0 0; padding-left: 18px; } }
    @media (max-width: 720px) { .grid { grid-template-columns: 1fr; } .span-2 { grid-column: span 1; } }
  `],
})
export class NovoContatoDialogComponent implements OnInit {
  readonly ref = inject<MatDialogRef<NovoContatoDialogComponent, Contato>>(MatDialogRef);
  private readonly data = inject<{ contato?: Contato; clienteId?: string } | null>(MAT_DIALOG_DATA, { optional: true });
  readonly contato = this.data?.contato;
  private readonly svc = inject(ContatosHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly rotulos = ROTULOS;
  readonly enviarOcr = (f: File) => this.svc.porDocumento(f);
  readonly descreverTexto = (t: string) => this.svc.porTexto(t);
  readonly clientes = signal<ClienteOpcao[]>([]);
  readonly carregando = signal(true);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly errosCampos = signal<string[]>([]);
  private readonly clienteSel = signal<string>(this.contato?.clienteId ?? this.data?.clienteId ?? '');
  readonly brasil = computed(() => this.clientes().find((c) => c.value === this.clienteSel())?.pais === 'BR');

  readonly form = new FormGroup({
    clienteId: new FormControl(this.contato?.clienteId ?? this.data?.clienteId ?? '', { nonNullable: true, validators: [Validators.required] }),
    nome: new FormControl(this.contato?.nome ?? '', { nonNullable: true, validators: [Validators.required, Validators.minLength(2)] }),
    email: new FormControl(this.contato?.email ?? '', { nonNullable: true, validators: [Validators.email] }),
    telefone: new FormControl(this.contato?.telefone ?? '', { nonNullable: true }),
    cargo: new FormControl(this.contato?.cargo ?? '', { nonNullable: true }),
    departamento: new FormControl(this.contato?.departamento ?? '', { nonNullable: true }),
    status: new FormControl(this.contato?.status ?? 'ATIVO', { nonNullable: true }),
    principal: new FormControl(this.contato?.principal ?? false, { nonNullable: true }),
    observacoes: new FormControl(this.contato?.observacoes ?? '', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.svc.clientes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.clientes.set(l); this.carregando.set(false); },
      error: (e: Error) => { this.carregando.set(false); this.erro.set(e.message); },
    });
    this.form.controls.clienteId.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((v) => this.clienteSel.set(v ?? ''));
  }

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
    this.form.markAllAsTouched();
    if (this.form.invalid || this.salvando()) return;
    const v = this.form.getRawValue();
    if (!v.email.trim() && !v.telefone.trim()) {
      this.erro.set('Informe e-mail ou telefone do contato.');
      return;
    }
    const req = { ...v, status: v.status as 'ATIVO' | 'INATIVO', version: this.contato?.version };
    this.salvando.set(true);
    this.erro.set(null);
    const obs = this.contato ? this.svc.atualizar(this.contato.id, req) : this.svc.criar(req);
    obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (c) => { this.salvando.set(false); this.ref.close(c); },
      error: (e: Error) => {
        this.salvando.set(false);
        this.errosCampos.set(aplicarErrosCampos(this.form, e, ROTULOS));
        this.erro.set(e.message);
      },
    });
  }
}
