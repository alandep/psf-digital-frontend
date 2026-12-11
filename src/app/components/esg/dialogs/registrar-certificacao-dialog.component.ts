import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AbstractControl, FormControl, FormGroup, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';

import { CertificacaoEsg, EsgHttpService, TIPO_CERT_LABEL, TipoCertificacaoEsg } from '../../../services/esg/esg-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { aplicarErrosCampos } from '../../../services/http-erro';
import { parseIsoDate, toIsoDate } from '../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import { AplicacaoIa, PreencherComIaComponent } from '../../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';

const ROTULOS: Record<string, string> = {
  tipo: 'Tipo', emissor: 'Emissor', numero: 'Número', validoDe: 'Válido de', validoAte: 'Válido até', exportId: 'Exportação',
  produtoId: 'Produto', observacoes: 'Observações',
};

/**
 * Registrar Certificação ESG. Exportação e produto são combos do EIP; datas com datepicker (aceita digitação).
 * "Preencher com IA" lê o certificado escaneado (OCR Gemini) ou uma descrição em texto.
 */
@Component({
  selector: 'app-registrar-certificacao-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  providers: [...PT_BR_DATE_PROVIDERS],
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatDatepickerModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatProgressBarModule, MatSelectModule, RefAutocompleteComponent, PreencherComIaComponent],
  template: `
    <div class="dlg-head"><mat-icon>verified</mat-icon><div><h2>{{ cert ? 'Editar Certificação' : 'Registrar Certificação' }}</h2>
      <p>Certificação ESG vinculada a uma exportação ou produto</p></div>
      <button mat-icon-button (click)="ref.close()" aria-label="Fechar"><mat-icon>close</mat-icon></button></div>
    @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (!cert) {
        <app-preencher-com-ia [enviar]="enviarOcr" [descrever]="descreverTexto" [rotulos]="rotulos" (aplicado)="aplicarIa($event)"
          descricao="Envie o certificado (PDF ou imagem) ou descreva-o. A IA sugere tipo, emissor, número e validade."
          exemploTexto="Ex.: Certificado Orgânico IBD nº BR-BIO-123, válido de 01/03/2025 a 28/02/2026, para café arábica"></app-preencher-com-ia>
      }
      @if (erro(); as e) { <div class="form-error" role="alert"><mat-icon>error_outline</mat-icon><div>{{ e }}
        @if (errosCampos().length) { <ul>@for (m of errosCampos(); track m) { <li>{{ m }}</li> }</ul> }</div></div> }
      <form [formGroup]="form" class="grid">
        <mat-form-field appearance="outline"><mat-label>Tipo de Certificação</mat-label>
          <mat-select formControlName="tipo" required>@for (t of tipos; track t) { <mat-option [value]="t">{{ tipoLabel[t] }}</mat-option> }</mat-select>
          <mat-error>Selecione o tipo.</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Emissor</mat-label>
          <input matInput formControlName="emissor" required maxlength="200" placeholder="Ex.: IBD, Ecocert, Rainforest Alliance">
          <mat-error>{{ msg('emissor', 'Informe o emissor.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Válido De</mat-label>
          <input matInput [matDatepicker]="de" formControlName="validoDe" required placeholder="dd/mm/aaaa">
          <mat-datepicker-toggle matIconSuffix [for]="de"></mat-datepicker-toggle><mat-datepicker #de></mat-datepicker>
          <mat-error>{{ msg('validoDe', 'Informe uma data válida.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Válido Até</mat-label>
          <input matInput [matDatepicker]="ate" formControlName="validoAte" required placeholder="dd/mm/aaaa" [min]="form.controls.validoDe.value">
          <mat-datepicker-toggle matIconSuffix [for]="ate"></mat-datepicker-toggle><mat-datepicker #ate></mat-datepicker>
          <mat-error>{{ msg('validoAte', 'Deve ser igual ou posterior ao início.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Número do Certificado</mat-label>
          <input matInput formControlName="numero" required maxlength="80"><mat-error>{{ msg('numero', 'Número inválido.') }}</mat-error></mat-form-field>
        <app-ref-autocomplete label="Exportação" formControlName="exportId" [options]="exportacoes()" [loading]="carregando()"
          placeholder="Buscar exportação..."></app-ref-autocomplete>
        <app-ref-autocomplete label="Produto" formControlName="produtoId" [options]="produtos()" [loading]="carregando()"
          placeholder="Buscar produto..."></app-ref-autocomplete>
        <p class="dica">Vincule a uma exportação (vale só para ela) ou a um produto (vale para todas as exportações desse produto).</p>
        <mat-form-field appearance="outline" class="span-2"><mat-label>Observações</mat-label>
          <textarea matInput rows="2" formControlName="observacoes" maxlength="2000"></textarea></mat-form-field>
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button (click)="ref.close()">Cancelar</button>
      <button mat-flat-button color="primary" [disabled]="salvando()" (click)="salvar()"><mat-icon>save</mat-icon> {{ cert ? 'Salvar' : 'Registrar' }}</button>
    </mat-dialog-actions>`,
  styles: [`
    .dlg-head { display: flex; align-items: center; gap: 12px; padding: 16px 24px 8px; background: #1b5e20; color: #fff; div { flex: 1; }
      h2 { margin: 0; } p { margin: 2px 0 0; opacity: .85; font-size: 13px; } button { color: #fff; } }
    .grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 4px 16px; padding-top: 12px; align-items: start; }
    .span-2 { grid-column: span 2; } .dica { grid-column: span 2; font-size: 12px; color: #757575; margin: -4px 0 8px; }
    .form-error { display: flex; gap: 8px; background: #ffebee; color: #b71c1c; padding: 10px; border-radius: 8px; margin: 8px 0; ul { margin: 4px 0 0; padding-left: 18px; } }
    @media (max-width: 720px) { .grid { grid-template-columns: 1fr; } .span-2, .dica { grid-column: span 1; } }
  `],
})
export class RegistrarCertificacaoDialogComponent implements OnInit {
  readonly ref = inject<MatDialogRef<RegistrarCertificacaoDialogComponent, CertificacaoEsg>>(MatDialogRef);
  readonly cert = inject<{ certificacao?: CertificacaoEsg } | null>(MAT_DIALOG_DATA, { optional: true })?.certificacao;
  private readonly svc = inject(EsgHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly rotulos = ROTULOS;
  readonly tipoLabel: Record<string, string | undefined> = TIPO_CERT_LABEL;
  readonly tipos = Object.keys(TIPO_CERT_LABEL) as TipoCertificacaoEsg[];
  readonly enviarOcr = (f: File) => this.svc.porDocumento(f);
  readonly descreverTexto = (t: string) => this.svc.porTexto(t);
  readonly exportacoes = signal<RefOption[]>([]);
  readonly produtos = signal<RefOption[]>([]);
  readonly carregando = signal(true);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly errosCampos = signal<string[]>([]);

  readonly form = new FormGroup({
    tipo: new FormControl<string>(this.cert?.tipo ?? '', { nonNullable: true, validators: [Validators.required] }),
    emissor: new FormControl(this.cert?.emissor ?? '', { nonNullable: true, validators: [Validators.required, Validators.minLength(2)] }),
    numero: new FormControl(this.cert?.numero ?? '', { nonNullable: true, validators: [Validators.required, Validators.pattern(/^[A-Za-z0-9][A-Za-z0-9 ./_-]{1,79}$/)] }),
    validoDe: new FormControl<Date | null>(parseIsoDate(this.cert?.validoDe), { validators: [Validators.required] }),
    validoAte: new FormControl<Date | null>(parseIsoDate(this.cert?.validoAte), { validators: [Validators.required, (c) => this.depoisDoInicio(c)] }),
    exportId: new FormControl(this.cert?.exportId ?? '', { nonNullable: true }),
    produtoId: new FormControl(this.cert?.produtoId ?? '', { nonNullable: true }),
    observacoes: new FormControl(this.cert?.observacoes ?? '', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.svc.opcoes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (o) => { this.exportacoes.set(o.exportacoes); this.produtos.set(o.produtos); this.carregando.set(false); },
      error: (e: Error) => { this.carregando.set(false); this.erro.set(e.message); },
    });
    this.form.controls.validoDe.valueChanges.pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.form.controls.validoAte.updateValueAndValidity({ emitEvent: false }));
  }

  private depoisDoInicio(c: AbstractControl): ValidationErrors | null {
    const de = this.form?.controls.validoDe.value;
    return de && c.value && (c.value as Date) < de ? { servidor: 'Deve ser igual ou posterior ao início' } : null;
  }

  aplicarIa(a: AplicacaoIa): void {
    for (const s of a.sugestoes) {
      const c = this.form.get(s.field);
      if (!c || !s.value) continue;
      c.setValue(s.field === 'validoDe' || s.field === 'validoAte' ? parseIsoDate(s.value) : s.value);
      c.markAsDirty();
    }
  }

  msg(campo: string, padrao: string): string {
    return (this.form.get(campo)?.getError('servidor') as string) ?? padrao;
  }

  salvar(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.salvando()) return;
    const v = this.form.getRawValue();
    if (!v.exportId && !v.produtoId) {
      this.erro.set('Vincule a certificação a uma exportação ou a um produto.');
      return;
    }
    const req = {
      tipo: v.tipo as TipoCertificacaoEsg, emissor: v.emissor, numero: v.numero, validoDe: toIsoDate(v.validoDe)!,
      validoAte: toIsoDate(v.validoAte)!, exportId: v.exportId || null, produtoId: v.produtoId || null,
      observacoes: v.observacoes || null, version: this.cert?.version,
    };
    this.salvando.set(true);
    this.erro.set(null);
    const obs = this.cert ? this.svc.atualizar(this.cert.id, req) : this.svc.criar(req);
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
