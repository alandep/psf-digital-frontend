import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import { cnpjValidator } from '../../../shared/validators/br-document.validators';
import { aplicarErrosCampos } from '../../../services/http-erro';
import { PAISES, telefoneInternacional } from '../../../shared/data/paises';
import {
  Convite, ConvitesHttpService, DOCUMENTOS_FISCAIS, DadosConvite, OpcoesConvite
} from '../../../services/super-admin/convites-http.service';
import { ConfirmarAcaoDialogComponent } from '../../admin/usuarios/confirmar-acao-dialog/confirmar-acao-dialog.component';

const ROTULOS: Record<string, string> = {
  nome: 'Nome completo', email: 'E-mail', telefone: 'Telefone', empresa: 'Empresa', pais: 'País', cnpj: 'CNPJ',
  taxIdType: 'Documento fiscal', taxId: 'Número fiscal', segmento: 'Segmento', diasTeste: 'Período', modulos: 'Módulos',
  limites: 'Limites', observacoes: 'Observações'
};

/** Criar/editar Convite de Experimentação. "Salvar sem enviar" deixa em rascunho; "Enviar convite" dispara o e-mail. */
@Component({
  selector: 'app-convite-dialog',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule,
    MatCheckboxModule, MatIconModule, MatProgressBarModule, MatSlideToggleModule, InputMaskDirective],
  template: `
    <h2 mat-dialog-title>{{ c ? 'Editar convite' : 'Novo convite de experimentação' }}</h2>
    @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      <form [formGroup]="form" class="grid">
        <h3 class="sec full">Convidado</h3>
        <mat-form-field appearance="outline"><mat-label>Nome completo</mat-label>
          <input matInput formControlName="nome" maxlength="160" required><mat-error>{{ msg('nome', 'Informe o nome completo') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>E-mail</mat-label>
          <input matInput formControlName="email" type="email" maxlength="160" required>
          <mat-error>{{ msg('email', 'E-mail inválido') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Telefone (opcional)</mat-label>
          <input matInput formControlName="telefone" maxlength="24" inputmode="tel" [placeholder]="'+' + ddi() + ' ...'">
          <mat-hint>Com DDI. Sem "+", usamos o DDI do país (+{{ ddi() }}).</mat-hint>
          <mat-error>{{ msg('telefone', 'Telefone inválido') }}</mat-error></mat-form-field>

        <h3 class="sec full">Empresa</h3>
        <mat-form-field appearance="outline"><mat-label>Empresa</mat-label>
          <input matInput formControlName="empresa" maxlength="200" required><mat-error>{{ msg('empresa', 'Informe a empresa') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>País da empresa</mat-label>
          <mat-select formControlName="pais" required>
            @for (p of paises; track p.codigo) { <mat-option [value]="p.codigo">{{ p.nome }}</mat-option> }
          </mat-select></mat-form-field>
        @if (brasileira()) {
          <mat-form-field appearance="outline"><mat-label>CNPJ (opcional)</mat-label>
            <input matInput formControlName="cnpj" appMask="cnpj" inputmode="numeric" placeholder="00.000.000/0000-00">
            <mat-hint>O convidado confirma o CNPJ na ativação.</mat-hint>
            <mat-error>{{ msg('cnpj', 'CNPJ inválido') }}</mat-error></mat-form-field>
        } @else {
          <mat-form-field appearance="outline"><mat-label>Documento fiscal (opcional)</mat-label>
            <mat-select formControlName="taxIdType">
              <mat-option [value]="null">Não informar</mat-option>
              @for (d of documentos; track d.valor) { <mat-option [value]="d.valor">{{ d.rotulo }}</mat-option> }
            </mat-select><mat-error>{{ msg('taxIdType', 'Informe o tipo') }}</mat-error></mat-form-field>
          <mat-form-field appearance="outline"><mat-label>Número fiscal</mat-label>
            <input matInput formControlName="taxId" maxlength="40"></mat-form-field>
        }
        <mat-form-field appearance="outline"><mat-label>Segmento (opcional)</mat-label>
          <input matInput formControlName="segmento" maxlength="80"></mat-form-field>

        <h3 class="sec full">Experimentação</h3>
        <mat-form-field appearance="outline"><mat-label>Período</mat-label>
          <mat-select formControlName="diasTeste" required>
            @for (d of data.opcoes.dias; track d) { <mat-option [value]="d">{{ d }} dias</mat-option> }
          </mat-select>
          <mat-hint>Conta a partir da ativação pelo convidado.</mat-hint></mat-form-field>
        <div class="toggle">
          <mat-slide-toggle formControlName="dadosDemo">Criar dados demonstrativos</mat-slide-toggle>
          <small>Clientes, produtos e exportações fictícios marcados como [DEMO], removíveis depois.</small>
        </div>
        <mat-form-field appearance="outline"><mat-label>Limite de créditos de IA</mat-label>
          <input matInput formControlName="limiteIa" type="number" min="0">
          <mat-hint>Vazio = limite do plano Business</mat-hint></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Limite de páginas de OCR</mat-label>
          <input matInput formControlName="limiteOcr" type="number" min="0">
          <mat-hint>Vazio = limite do plano Business</mat-hint></mat-form-field>

        <div class="full modulos">
          <div class="mod-head"><span>Módulos liberados</span>
            <button mat-button type="button" (click)="todos(true)">Todos</button>
            <button mat-button type="button" (click)="todos(false)">Nenhum</button></div>
          <div class="mod-grid">
            @for (m of modulos; track m.chave) {
              <mat-checkbox [checked]="selecionados().includes(m.chave)" (change)="alternar(m.chave, $event.checked)">{{ m.rotulo }}</mat-checkbox>
            }
          </div>
          @if (!selecionados().length) { <small class="aviso">Selecione ao menos um módulo.</small> }
        </div>

        <mat-form-field appearance="outline" class="full"><mat-label>Observações internas</mat-label>
          <textarea matInput formControlName="observacoes" rows="3" maxlength="2000"></textarea>
          <mat-hint>Não aparecem para o convidado.</mat-hint></mat-form-field>
      </form>
      @if (erros().length) { <div class="erro"><mat-icon>error_outline</mat-icon> {{ erros().join(' • ') }}</div> }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close [disabled]="salvando()">Cancelar</button>
      <button mat-stroked-button (click)="salvar(false)" [disabled]="salvando() || invalido()">
        <mat-icon>save</mat-icon> {{ c ? 'Salvar' : 'Salvar sem enviar' }}</button>
      @if (!c) {
        <button mat-raised-button color="primary" (click)="salvar(true)" [disabled]="salvando() || invalido()">
          <mat-icon>send</mat-icon> Enviar convite</button>
      }
    </mat-dialog-actions>
  `,
  styles: [`.grid { display: grid; grid-template-columns: 1fr 1fr; gap: 0 12px; margin-top: 4px; } .full { grid-column: 1 / -1; }
    mat-dialog-content { min-width: min(720px, 92vw); }
    .sec { margin: 8px 0 10px; font-size: .82rem; font-weight: 700; letter-spacing: .04em; text-transform: uppercase; color: #1565c0; }
    .toggle { display: flex; flex-direction: column; gap: 4px; padding: 6px 0 16px; small { color: #78909c; font-size: .78rem; } }
    .modulos { border: 1px solid #e3eaf2; border-radius: 10px; padding: 10px 14px; margin: 4px 0 16px; }
    .mod-head { display: flex; align-items: center; gap: 4px; span { font-weight: 600; color: #37474f; margin-right: auto; } }
    .mod-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: 2px 12px; }
    .aviso { color: #c62828; font-size: .78rem; }
    .erro { display: flex; gap: 6px; align-items: center; color: #c62828; font-size: 13px; }
    @media (max-width: 640px) { .grid { grid-template-columns: 1fr; } }`]
})
export class ConviteDialogComponent {
  data = inject<{ convite: Convite | null; opcoes: OpcoesConvite }>(MAT_DIALOG_DATA);
  private ref = inject(MatDialogRef<ConviteDialogComponent>);
  private http = inject(ConvitesHttpService);
  private dialog = inject(MatDialog);
  private fb = inject(FormBuilder);
  readonly c = this.data.convite;
  readonly paises = PAISES;
  readonly documentos = DOCUMENTOS_FISCAIS;
  readonly modulos = Object.entries(this.data.opcoes.modulos).map(([chave, rotulo]) => ({ chave, rotulo }));
  readonly salvando = signal(false);
  readonly erros = signal<string[]>([]);
  readonly selecionados = signal<string[]>(this.c ? [...this.c.modulos] : this.modulos.map((m) => m.chave));

  form = this.fb.group({
    nome: [this.c?.nome ?? '', Validators.required],
    email: [this.c?.email ?? '', [Validators.required, Validators.email]],
    telefone: [this.c?.telefone ?? ''],
    empresa: [this.c?.empresa ?? '', Validators.required],
    pais: [this.c?.pais ?? 'BR', Validators.required],
    cnpj: [this.c?.cnpj ?? '', cnpjValidator()],
    taxIdType: [this.c?.taxIdType ?? null as string | null],
    taxId: [this.c?.taxId ?? ''],
    segmento: [this.c?.segmento ?? ''],
    diasTeste: [this.c?.diasTeste ?? 30, Validators.required],
    limiteIa: [this.c ? this.c.limiteIa : 1000 as number | null, Validators.min(0)],
    limiteOcr: [this.c ? this.c.limiteOcr : 300 as number | null, Validators.min(0)],
    dadosDemo: [this.c?.dadosDemo ?? true],
    observacoes: [this.c?.observacoes ?? '']
  });

  brasileira(): boolean { return this.form.controls.pais.value === 'BR'; }
  ddi(): string { return PAISES.find((p) => p.codigo === this.form.controls.pais.value)?.ddi ?? '55'; }
  invalido(): boolean { return this.form.invalid || !this.selecionados().length; }

  alternar(chave: string, marcado: boolean): void {
    this.selecionados.update((l) => (marcado ? [...new Set([...l, chave])] : l.filter((x) => x !== chave)));
  }
  todos(marcar: boolean): void { this.selecionados.set(marcar ? this.modulos.map((m) => m.chave) : []); }

  msg(campo: string, padrao: string): string {
    return (this.form.get(campo)?.getError('servidor') as string) ?? padrao;
  }

  private dados(): DadosConvite {
    const v = this.form.getRawValue();
    const br = v.pais === 'BR';
    const num = (x: number | null | undefined) => (x === null || x === undefined || String(x) === '' ? null : Number(x));
    return {
      nome: (v.nome ?? '').trim(), email: (v.email ?? '').trim(), telefone: telefoneInternacional(v.telefone, v.pais),
      empresa: (v.empresa ?? '').trim(), pais: v.pais ?? 'BR', cnpj: br ? (v.cnpj || null) : null,
      taxIdType: br ? null : (v.taxIdType || null), taxId: br ? null : ((v.taxId ?? '').trim() || null),
      segmento: (v.segmento ?? '').trim() || null, diasTeste: Number(v.diasTeste), modulos: this.selecionados(),
      limiteIa: num(v.limiteIa), limiteOcr: num(v.limiteOcr), dadosDemo: !!v.dadosDemo, observacoes: (v.observacoes ?? '').trim() || null
    };
  }

  salvar(enviar: boolean): void {
    if (this.invalido()) { this.form.markAllAsTouched(); return; }
    const d = this.dados();
    if (!enviar) { this.executar(d, false); return; }
    this.dialog.open(ConfirmarAcaoDialogComponent, {
      width: '440px', data: {
        title: 'Enviar convite agora?', icon: 'forward_to_inbox', iconColor: '#2196f3', confirmText: 'Enviar', confirmColor: 'primary',
        message: `Um e-mail com o link de ativação será enviado para ${d.email}. O link vale por 7 dias.`
      }
    }).afterClosed().subscribe((ok) => { if (ok) { this.executar(d, true); } });
  }

  private executar(d: DadosConvite, enviar: boolean): void {
    this.salvando.set(true);
    this.erros.set([]);
    const r = this.c ? this.http.atualizar(this.c.id, d, this.c.version) : this.http.criar(d, enviar);
    r.subscribe({
      next: (x) => this.ref.close({ convite: x, enviado: enviar }),
      error: (e: Error) => { this.salvando.set(false); const m = aplicarErrosCampos(this.form, e, ROTULOS); this.erros.set(m.length ? m : [e.message]); }
    });
  }
}
