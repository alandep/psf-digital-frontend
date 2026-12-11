import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatTooltipModule } from '@angular/material/tooltip';

import { SancoesHttpService, mensagemErroCompliance } from '../../../services/compliance/due-diligence-http.service';
import { RegulamentacoesHttpService } from '../../../services/compliance/regulamentacoes-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import { isValidCnpj, isValidCpf } from '../../../shared/validators/br-document.validators';
import { IaResumo } from '../../../../types/regulamentacoes';
import {
  CODIGO_LISTA_LABEL, CodigoLista, Importacao, LayoutImportacao, ListaSancoes, ORIGEM_LISTA_LABEL, OrigemLista,
  STATUS_SANCAO_LABEL, TIPO_ENTIDADE_LABEL, TipoEntidadeSancao, VerificacaoDetalhe, VerificacaoSancao,
} from '../../../../types/sancoes';

const ERRO = 'Sanções';
const COMUNS = `
  h2 { display: flex; align-items: center; gap: 8px; } h4 { margin: 16px 0 6px; }
  .grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 4px 16px; padding-top: 8px; }
  .span-2 { grid-column: span 2; } .full { width: 100%; }
  .form-error { display: flex; gap: 8px; align-items: center; background: #ffebee; color: #b71c1c; padding: 10px; border-radius: 8px; margin-bottom: 8px; }
  .info { display: flex; gap: 8px; align-items: center; background: #e3f2fd; color: #0d47a1; padding: 10px; border-radius: 8px; margin-bottom: 8px; }
  .linha { display: flex; align-items: center; gap: 10px; padding: 6px 0; border-bottom: 1px solid #eee; font-size: 13px; }
  .muted { color: #757575; font-size: 12px; } .flex1 { flex: 1; }
  .pill { background: #ede7f6; color: #4527a0; border-radius: 12px; padding: 2px 10px; font-size: 12px; }
  @media (max-width: 720px) { .grid { grid-template-columns: 1fr; } .span-2 { grid-column: span 1; } }
`;

/** Nova Verificação (Requisito 11): entidade, documento com máscara/validação, país e tipo. */
@Component({
  selector: 'app-nova-verificacao-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule,
    MatProgressBarModule, MatSelectModule, RefAutocompleteComponent, InputMaskDirective],
  template: `
    <h2 mat-dialog-title><mat-icon>search</mat-icon> Nova Verificação</h2>
    @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (erro(); as e) { <div class="form-error" role="alert"><mat-icon>error_outline</mat-icon>{{ e }}</div> }
      <form [formGroup]="form" class="grid">
        <mat-form-field appearance="outline" class="span-2">
          <mat-label>Nome da entidade</mat-label>
          <input matInput formControlName="entityName" required autocomplete="off">
          <mat-error>Informe o nome.</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Tipo de entidade</mat-label>
          <mat-select formControlName="entityType" required>
            @for (t of tipos; track t.value) { <mat-option [value]="t.value">{{ t.label }}</mat-option> }
          </mat-select>
        </mat-form-field>
        <app-ref-autocomplete label="País" formControlName="country" [options]="paises()" placeholder="Buscar país..."></app-ref-autocomplete>
        <mat-form-field appearance="outline" class="span-2">
          <mat-label>{{ mascara() === 'cpf' ? 'CPF' : mascara() === 'cnpj' ? 'CNPJ' : 'Documento / Identificador (opcional)' }}</mat-label>
          @if (mascara(); as m) { <input matInput [appMask]="m" formControlName="taxId" autocomplete="off"> }
          @else { <input matInput formControlName="taxId" autocomplete="off" maxlength="40" placeholder="Passaporte, IMO, Tax ID..."> }
          <mat-error>{{ form.controls.taxId.getError('documento') ?? form.controls.taxId.getError('servidor') }}</mat-error>
        </mat-form-field>
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button (click)="ref.close()">Cancelar</button>
      <button mat-flat-button color="primary" [disabled]="salvando()" (click)="verificar()"><mat-icon>shield</mat-icon> Verificar</button>
    </mat-dialog-actions>`,
  styles: [COMUNS],
})
export class NovaVerificacaoDialogComponent implements OnInit {
  readonly ref = inject<MatDialogRef<NovaVerificacaoDialogComponent, VerificacaoSancao[]>>(MatDialogRef);
  private readonly svc = inject(SancoesHttpService);
  private readonly refs = inject(RegulamentacoesHttpService);
  private readonly destroyRef = inject(DestroyRef);
  readonly tipos = (Object.keys(TIPO_ENTIDADE_LABEL) as TipoEntidadeSancao[]).map((v) => ({ value: v, label: TIPO_ENTIDADE_LABEL[v] }));
  readonly paises = signal<RefOption[]>([]);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  private readonly tipo = signal<TipoEntidadeSancao>('PESSOA_JURIDICA');
  private readonly pais = signal('');
  readonly mascara = computed<'cpf' | 'cnpj' | null>(() => this.pais() !== 'BR' ? null
    : this.tipo() === 'PESSOA_FISICA' ? 'cpf' : this.tipo() === 'PESSOA_JURIDICA' ? 'cnpj' : null);

  readonly form = new FormGroup({
    entityName: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.minLength(2)] }),
    entityType: new FormControl<TipoEntidadeSancao>('PESSOA_JURIDICA', { nonNullable: true }),
    country: new FormControl('', { nonNullable: true }),
    taxId: new FormControl('', { nonNullable: true, validators: [(c) => {
      const v = String(c.value ?? '').trim();
      const m = this.mascara?.();
      if (!v || !m) return null;
      return (m === 'cpf' ? isValidCpf(v) : isValidCnpj(v)) ? null : { documento: m === 'cpf' ? 'CPF inválido' : 'CNPJ inválido' };
    }] }),
  });

  ngOnInit(): void {
    this.refs.paises().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => this.paises.set(l), error: () => undefined });
    this.form.controls.entityType.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((t) => { this.tipo.set(t); this.form.controls.taxId.setValue(''); });
    this.form.controls.country.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((p) => { this.pais.set(p ?? ''); this.form.controls.taxId.updateValueAndValidity(); });
  }

  verificar(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.salvando()) return;
    const v = this.form.getRawValue();
    this.salvando.set(true);
    this.erro.set(null);
    this.svc.novaVerificacao({ entityName: v.entityName.trim(), entityType: v.entityType, country: v.country || null, taxId: v.taxId || null })
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: (r) => { this.salvando.set(false); this.ref.close(r); },
        error: (e: Error & { errors?: { field?: string; message?: string }[] }) => {
          this.salvando.set(false);
          for (const it of e.errors ?? []) { const c = it.field ? this.form.get(it.field) : null; if (c) c.setErrors({ servidor: it.message }); }
          this.erro.set(mensagemErroCompliance(e, ERRO));
        },
      });
  }
}

/** Listas de sanções (Requisito 10): cadastro, ativação, importação CSV (com confirmação parcial) e fonte oficial. */
@Component({
  selector: 'app-listas-sancoes-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatProgressBarModule, MatSelectModule, MatSlideToggleModule, MatTooltipModule],
  template: `
    <h2 mat-dialog-title><mat-icon>list_alt</mat-icon> Listas de sanções</h2>
    @if (ocupado()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (erro(); as e) { <div class="form-error" role="alert"><mat-icon>error_outline</mat-icon>{{ e }}</div> }
      @if (layout(); as l) {
        <div class="info"><mat-icon>info</mat-icon><span>CSV com cabeçalho <b>{{ l.colunas.join(l.separador) }}</b>; separador "{{ l.separador }}", vários valores com "{{ l.separadorMultiplos }}". Tipos: PESSOA_FISICA, PESSOA_JURIDICA, EMBARCACAO, AERONAVE. Data dd/MM/aaaa ou aaaa-MM-dd.</span></div>
      }
      @for (l of listas(); track l.id) {
        <div class="linha">
          <mat-slide-toggle [checked]="l.ativa" (change)="alternar(l, $event.checked)" [matTooltip]="l.ativa ? 'Desativar' : 'Ativar'"></mat-slide-toggle>
          <div class="flex1"><b>{{ l.nome }}</b> <span class="pill">{{ codigos[l.codigo] }}</span>
            <div class="muted">{{ origens[l.origem] }} · {{ l.totalEntradas }} entradas · atualizada {{ l.ultimaAtualizacao ? (l.ultimaAtualizacao | date: 'dd/MM/yyyy HH:mm') : 'nunca' }}</div></div>
          <input #csv type="file" hidden accept=".csv,text/csv,text/plain" (change)="importar(l, csv)">
          <button mat-stroked-button (click)="csv.click()" [disabled]="ocupado()"><mat-icon>upload</mat-icon> Importar CSV</button>
          @if (l.fonteUrl) { <button mat-stroked-button (click)="sincronizar(l)" [disabled]="ocupado()" [matTooltip]="l.fonteUrl"><mat-icon>cloud_sync</mat-icon> Ler fonte</button> }
        </div>
      } @empty { <p class="muted">Nenhuma lista configurada. Cadastre abaixo a lista oficial que sua empresa usa (OFAC, UE, ONU, UK) e importe o arquivo publicado pelo órgão.</p> }

      @if (pendente(); as p) {
        <div class="form-error"><mat-icon>warning</mat-icon><div>
          {{ p.r.rejeitadas }} linha(s) inválida(s); {{ p.r.importadas }} válida(s).
          <ul>@for (x of p.r.linhasRejeitadas.slice(0, 10); track x.linha) { <li>Linha {{ x.linha }}: {{ x.motivo }}</li> }</ul>
          <button mat-flat-button color="warn" (click)="confirmarParcial()">Importar somente as válidas</button>
          <button mat-button (click)="pendente.set(null)">Cancelar</button></div></div>
      }
      @if (resultado(); as r) { <div class="info"><mat-icon>check_circle</mat-icon>{{ r }}</div> }

      <h4>Nova lista</h4>
      <form [formGroup]="form" class="grid">
        <mat-form-field appearance="outline"><mat-label>Lista</mat-label>
          <mat-select formControlName="codigo" required>@for (c of codigosOpcoes; track c.value) { <mat-option [value]="c.value">{{ c.label }}</mat-option> }</mat-select></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Nome</mat-label><input matInput formControlName="nome" required></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Origem</mat-label>
          <mat-select formControlName="origem" required>@for (o of origensOpcoes; track o.value) { <mat-option [value]="o.value">{{ o.label }}</mat-option> }</mat-select></mat-form-field>
        @if (form.controls.origem.value === 'FONTE_OFICIAL') {
          <mat-form-field appearance="outline"><mat-label>URL HTTPS da fonte (CSV)</mat-label><input matInput formControlName="fonteUrl" placeholder="https://"></mat-form-field>
        }
      </form>
      <button mat-flat-button color="primary" [disabled]="ocupado()" (click)="criar()"><mat-icon>add</mat-icon> Cadastrar lista</button>
    </mat-dialog-content>
    <mat-dialog-actions align="end"><button mat-button (click)="ref.close(alterou)">Fechar</button></mat-dialog-actions>`,
  styles: [COMUNS],
})
export class ListasSancoesDialogComponent implements OnInit {
  readonly ref = inject<MatDialogRef<ListasSancoesDialogComponent, boolean>>(MatDialogRef);
  private readonly svc = inject(SancoesHttpService);
  private readonly destroyRef = inject(DestroyRef);
  readonly codigos = CODIGO_LISTA_LABEL;
  readonly origens = ORIGEM_LISTA_LABEL;
  readonly codigosOpcoes = (Object.keys(CODIGO_LISTA_LABEL) as CodigoLista[]).map((v) => ({ value: v, label: CODIGO_LISTA_LABEL[v] }));
  readonly origensOpcoes = (Object.keys(ORIGEM_LISTA_LABEL) as OrigemLista[]).map((v) => ({ value: v, label: ORIGEM_LISTA_LABEL[v] }));
  readonly listas = signal<ListaSancoes[]>([]);
  readonly layout = signal<LayoutImportacao | null>(null);
  readonly ocupado = signal(false);
  readonly erro = signal<string | null>(null);
  readonly resultado = signal<string | null>(null);
  readonly pendente = signal<{ lista: ListaSancoes; file: File; r: Importacao } | null>(null);
  alterou = false;

  readonly form = new FormGroup({
    codigo: new FormControl<CodigoLista>('OFAC_SDN', { nonNullable: true }),
    nome: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    origem: new FormControl<OrigemLista>('IMPORTADA', { nonNullable: true }),
    fonteUrl: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.carregar();
    this.svc.layout().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => this.layout.set(l), error: () => undefined });
    this.form.controls.codigo.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((c) => {
      if (!this.form.controls.nome.dirty) this.form.controls.nome.setValue(CODIGO_LISTA_LABEL[c]);
    });
    this.form.controls.nome.setValue(CODIGO_LISTA_LABEL.OFAC_SDN);
  }

  private carregar(): void {
    this.svc.listas().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => this.listas.set(l), error: (e) => this.erro.set(mensagemErroCompliance(e, ERRO)),
    });
  }

  private executar<T>(obs: import('rxjs').Observable<T>, ok: (v: T) => void): void {
    this.ocupado.set(true);
    this.erro.set(null);
    this.resultado.set(null);
    obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (v) => { this.ocupado.set(false); ok(v); },
      error: (e) => { this.ocupado.set(false); this.erro.set(mensagemErroCompliance(e, ERRO)); },
    });
  }

  criar(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    const v = this.form.getRawValue();
    this.executar(this.svc.criarLista({ ...v, fonteUrl: v.origem === 'FONTE_OFICIAL' ? v.fonteUrl : null, ativa: true }), () => {
      this.alterou = true; this.resultado.set('Lista cadastrada.'); this.carregar();
    });
  }

  alternar(l: ListaSancoes, ativa: boolean): void {
    this.executar(this.svc.atualizarLista(l.id, { ativa, version: l.version }), () => { this.alterou = true; this.carregar(); });
  }

  importar(l: ListaSancoes, input: HTMLInputElement): void {
    const f = input.files?.[0];
    input.value = '';
    if (!f) return;
    this.executar(this.svc.importar(l.id, f, false), (r) => {
      if (!r.aplicada) { this.pendente.set({ lista: l, file: f, r }); return; }
      this.alterou = true;
      this.resultado.set(`${r.importadas} entrada(s) importada(s).`);
      this.carregar();
    });
  }

  confirmarParcial(): void {
    const p = this.pendente();
    if (!p) return;
    this.pendente.set(null);
    this.executar(this.svc.importar(p.lista.id, p.file, true), (r) => {
      this.alterou = true; this.resultado.set(`${r.importadas} entrada(s) importada(s); ${r.rejeitadas} rejeitada(s).`); this.carregar();
    });
  }

  sincronizar(l: ListaSancoes): void {
    this.executar(this.svc.sincronizar(l.id), (r) => {
      this.alterou = true; this.resultado.set(`Fonte lida: ${r.importadas} entrada(s); ${r.rejeitadas} rejeitada(s).`); this.carregar();
    });
  }
}

/** Detalhe da verificação: dados do match, decisão do analista com justificativa, histórico e resumo por IA. */
@Component({
  selector: 'app-verificacao-sancao-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatButtonToggleModule, MatFormFieldModule,
    MatIconModule, MatInputModule, MatProgressBarModule],
  template: `
    <h2 mat-dialog-title><mat-icon>shield</mat-icon> Verificação de sanções</h2>
    @if (ocupado()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (erro(); as e) { <div class="form-error" role="alert"><mat-icon>error_outline</mat-icon>{{ e }}</div> }
      @if (detalhe(); as d) {
        @let v = d.verificacao;
        <div class="grid">
          <div><div class="muted">Entidade</div><b>{{ v.entidadeNome }}</b> <span class="muted">{{ v.entidadeDocumento }}</span></div>
          <div><div class="muted">Tipo · País</div>{{ tipos[v.entidadeTipo] }} · {{ v.entidadePais ?? '—' }}</div>
          <div><div class="muted">Lista</div>{{ v.listaNome ?? '—' }}</div>
          <div><div class="muted">Nome na lista</div>{{ v.entradaNome ?? 'Sem correspondência' }}</div>
          <div><div class="muted">Confiança</div>{{ v.confiancaPercentual }}%</div>
          <div><div class="muted">Status</div><span class="pill">{{ status[v.status] }}</span></div>
          @if (v.entradaMotivo) { <div class="span-2"><div class="muted">Motivo da sanção</div>{{ v.entradaMotivo }}</div> }
          @if (v.justificativa) { <div class="span-2"><div class="muted">Decisão de {{ v.decididoPorNome }} em {{ v.decididoEm | date: 'dd/MM/yyyy HH:mm' }}</div>{{ v.justificativa }}</div> }
        </div>
        @if (v.entradaListaId) {
          <h4>Decisão do analista</h4>
          <form [formGroup]="form">
            <mat-button-toggle-group formControlName="status">
              <mat-button-toggle value="MATCH_CONFIRMADO">Confirmar match</mat-button-toggle>
              <mat-button-toggle value="FALSO_POSITIVO">Falso positivo</mat-button-toggle>
              <mat-button-toggle value="EM_ANALISE">Em análise</mat-button-toggle>
            </mat-button-toggle-group>
            <mat-form-field appearance="outline" class="full" style="margin-top:8px">
              <mat-label>Justificativa</mat-label>
              <textarea matInput formControlName="justification" rows="3"></textarea>
              <mat-hint align="end">{{ form.controls.justification.value.trim().length }}/20 mínimo</mat-hint>
              <mat-error>Informe ao menos 20 caracteres</mat-error>
            </mat-form-field>
            <button mat-flat-button color="primary" type="button" [disabled]="ocupado()" (click)="decidir()">Registrar decisão</button>
          </form>
        }
        <h4>Resumo por IA</h4>
        <button mat-stroked-button color="primary" [disabled]="ocupado()" (click)="gerarIa()"><mat-icon>auto_awesome</mat-icon> {{ ia() ? 'Atualizar' : 'Gerar resumo' }}</button>
        @if (ia(); as i) { <p>{{ i.summary }}</p> @if (i.suggestions.length) { <ul>@for (s of i.suggestions; track s) { <li>{{ s }}</li> }</ul> } }
        <h4>Histórico</h4>
        @for (h of d.historico; track h.id) { <div class="linha"><span class="muted">{{ h.ocorridoEm | date: 'dd/MM/yyyy HH:mm' }}</span><b>{{ h.evento }}</b><span class="muted">{{ h.usuarioNome }}</span></div> }
        @empty { <p class="muted">Sem eventos.</p> }
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end"><button mat-button (click)="ref.close(alterou)">Fechar</button></mat-dialog-actions>`,
  styles: [COMUNS],
})
export class VerificacaoSancaoDialogComponent implements OnInit {
  readonly ref = inject<MatDialogRef<VerificacaoSancaoDialogComponent, boolean>>(MatDialogRef);
  private readonly data = inject<{ id: string }>(MAT_DIALOG_DATA);
  private readonly svc = inject(SancoesHttpService);
  private readonly destroyRef = inject(DestroyRef);
  readonly tipos = TIPO_ENTIDADE_LABEL;
  readonly status = STATUS_SANCAO_LABEL;
  readonly detalhe = signal<VerificacaoDetalhe | null>(null);
  readonly ia = signal<IaResumo | null>(null);
  readonly ocupado = signal(true);
  readonly erro = signal<string | null>(null);
  alterou = false;
  readonly form = new FormGroup({
    status: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    justification: new FormControl('', { nonNullable: true, validators: [(c) => String(c.value ?? '').trim().length >= 20 ? null : { min: true }] }),
  });

  ngOnInit(): void { this.carregar(); }

  private carregar(): void {
    this.ocupado.set(true);
    this.svc.obter(this.data.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => { this.detalhe.set(d); this.ocupado.set(false); },
      error: (e) => { this.ocupado.set(false); this.erro.set(mensagemErroCompliance(e, ERRO)); },
    });
  }

  decidir(): void {
    const d = this.detalhe();
    this.form.markAllAsTouched();
    if (!d || this.form.invalid) return;
    const v = this.form.getRawValue();
    this.ocupado.set(true);
    this.svc.decidir(d.verificacao.id, v.status, v.justification.trim(), d.verificacao.version).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.alterou = true; this.form.reset(); this.carregar(); },
      error: (e) => { this.ocupado.set(false); this.erro.set(mensagemErroCompliance(e, ERRO)); },
    });
  }

  gerarIa(): void {
    this.ocupado.set(true);
    this.svc.ia(this.data.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => { this.ia.set(r); this.ocupado.set(false); },
      error: (e) => { this.ocupado.set(false); this.erro.set(mensagemErroCompliance(e, ERRO)); },
    });
  }
}
