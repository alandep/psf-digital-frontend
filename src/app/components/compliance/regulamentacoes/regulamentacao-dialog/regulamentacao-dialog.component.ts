import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';

import {
  RegulamentacoesHttpService,
  mensagemErroRegulamentacao,
} from '../../../../services/compliance/regulamentacoes-http.service';
import { RefOption } from '../../../../services/referencias/referencias.types';
import {
  AplicacaoIa,
  PreencherComIaComponent,
} from '../../../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { parseIsoDate, toIsoDate } from '../../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import { InputMaskDirective } from '../../../../shared/directives/input-mask.directive';
import {
  ArquivoRascunho,
  Criticidade,
  OcrResultado,
  Regulamentacao,
  RegulamentacaoCategoria,
  RegulamentacaoDetalhe,
  RegulamentacaoEntrada,
  RegulamentacaoOpcoes,
  RegulamentacaoStatus,
  RegulamentacaoTipo,
} from '../../../../../types/regulamentacoes';

export interface RegulamentacaoDialogData {
  /** Presente na edição (usa `version`); ausente no cadastro. */
  regulamentacao?: Regulamentacao;
}

type CampoErro = { field?: string; message?: string };

/** Rótulos dos campos para o console de IA e para as mensagens de erro. */
export const REGULAMENTACAO_CAMPOS: Record<string, string> = {
  officialNumber: 'Número oficial', title: 'Título', description: 'Descrição', country: 'País',
  regulatoryBodyId: 'Órgão regulador', category: 'Categoria', regulationType: 'Tipo', status: 'Status',
  criticality: 'Criticidade', publicationDate: 'Data de publicação', effectiveStartDate: 'Início da vigência',
  effectiveEndDate: 'Fim da vigência', officialSource: 'Fonte oficial', officialUrl: 'URL oficial',
  affectedProducts: 'Produtos afetados', affectedNcms: 'NCM afetados',
};

const URL_RE = /^https?:\/\/[^\s/$.?#][^\s]*$/i;
const DATAS = new Set(['publicationDate', 'effectiveStartDate', 'effectiveEndDate']);

/**
 * Nova Regulamentação / edição (Requisito 2). País, órgão e produtos são combos de cadastro; datas usam o
 * datepicker pt-BR (clique ou digitação dd/mm/aaaa); NCM com máscara. "Preencher com IA" lê o PDF da norma por OCR
 * e só aplica os campos confirmados pelo usuário; o arquivo enviado fica anexado ao cadastro.
 */
@Component({
  selector: 'app-regulamentacao-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    ReactiveFormsModule, MatDialogModule, MatButtonModule, MatChipsModule, MatDatepickerModule, MatFormFieldModule,
    MatIconModule, MatInputModule, MatProgressBarModule, MatSelectModule, RefAutocompleteComponent,
    PreencherComIaComponent, InputMaskDirective,
  ],
  providers: PT_BR_DATE_PROVIDERS,
  templateUrl: './regulamentacao-dialog.component.html',
  styleUrls: ['./regulamentacao-dialog.component.scss'],
})
export class RegulamentacaoDialogComponent implements OnInit {
  private readonly dialogRef = inject<MatDialogRef<RegulamentacaoDialogComponent, RegulamentacaoDetalhe>>(MatDialogRef);
  private readonly data = inject<RegulamentacaoDialogData | null>(MAT_DIALOG_DATA, { optional: true });
  private readonly svc = inject(RegulamentacoesHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly regulamentacao = this.data?.regulamentacao;
  readonly editando = !!this.regulamentacao;
  readonly rotulos = REGULAMENTACAO_CAMPOS;
  readonly enviarOcr = (f: File) => this.svc.preencherComIa(f);

  readonly opcoes = signal<RegulamentacaoOpcoes>({ categorias: [], tipos: [], status: [], criticidades: [] });
  readonly paises = signal<RefOption[]>([]);
  readonly todosOrgaos = signal<(RefOption & { pais?: string | null })[]>([]);
  readonly produtos = signal<RefOption[]>([]);
  readonly paisSelecionado = signal<string>(this.regulamentacao?.paisCodigo ?? '');
  /** Órgãos do país escolhido (Requisito 2.2); sem país, todos. */
  readonly orgaos = computed(() => {
    const p = this.paisSelecionado();
    const l = this.todosOrgaos();
    return p ? l.filter((o) => !o.pais || o.pais === p) : l;
  });
  readonly produtosSelecionados = signal<string[]>(this.regulamentacao?.produtosAfetados ?? []);
  readonly ncms = signal<string[]>(this.regulamentacao?.ncmAfetados ?? []);
  readonly anexo = signal<ArquivoRascunho | null>(null);

  readonly carregando = signal(true);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly errosCampos = signal<string[]>([]);
  readonly avisoIa = signal<string | null>(null);

  readonly form = new FormGroup({
    officialNumber: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] }),
    title: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(300)] }),
    description: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(4000)] }),
    country: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    regulatoryBodyId: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    category: new FormControl<RegulamentacaoCategoria | ''>('', { nonNullable: true, validators: [Validators.required] }),
    regulationType: new FormControl<RegulamentacaoTipo | ''>('', { nonNullable: true, validators: [Validators.required] }),
    status: new FormControl<RegulamentacaoStatus | ''>('ATIVA', { nonNullable: true, validators: [Validators.required] }),
    criticality: new FormControl<Criticidade | ''>('MEDIA', { nonNullable: true, validators: [Validators.required] }),
    publicationDate: new FormControl<Date | null>(null),
    effectiveStartDate: new FormControl<Date | null>(null, [Validators.required]),
    effectiveEndDate: new FormControl<Date | null>(null),
    officialSource: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(300)] }),
    officialUrl: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.pattern(URL_RE)] }),
    produtoBusca: new FormControl('', { nonNullable: true }),
    ncmEntrada: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    const r = this.regulamentacao;
    if (r) {
      this.form.patchValue({
        officialNumber: r.numeroOficial, title: r.titulo, description: r.descricao ?? '', country: r.paisCodigo,
        regulatoryBodyId: r.orgaoReguladorId, category: r.categoria, regulationType: r.tipo, status: r.status,
        criticality: r.criticidade, publicationDate: parseIsoDate(r.dataPublicacao),
        effectiveStartDate: parseIsoDate(r.vigenciaInicio), effectiveEndDate: parseIsoDate(r.vigenciaFim),
        officialSource: r.fonteOficial, officialUrl: r.urlOficial,
      });
    }
    this.form.controls.country.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((p) => {
      this.paisSelecionado.set(p ?? '');
      const orgao = this.form.controls.regulatoryBodyId.value;
      if (orgao && !this.orgaos().some((o) => o.value === orgao)) this.form.controls.regulatoryBodyId.setValue('');
    });
    this.form.controls.produtoBusca.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((id) => {
      if (!id) return;
      if (!this.produtosSelecionados().includes(id)) this.produtosSelecionados.set([...this.produtosSelecionados(), id]);
      queueMicrotask(() => this.form.controls.produtoBusca.setValue('', { emitEvent: false }));
    });
    this.carregar();
  }

  private carregar(): void {
    let pendentes = 4;
    const fim = () => { if (--pendentes === 0) this.carregando.set(false); };
    const falha = (e: unknown) => { this.erro.set(mensagemErroRegulamentacao(e)); fim(); };
    this.svc.opcoes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (o) => { this.opcoes.set(o); fim(); }, error: falha });
    this.svc.paises().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => { this.paises.set(l); fim(); }, error: falha });
    this.svc.orgaosReguladores().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => { this.todosOrgaos.set(l); fim(); }, error: falha });
    this.svc.produtos().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => { this.produtos.set(l); fim(); }, error: falha });
  }

  nomeProduto(id: string): string {
    const p = this.produtos().find((x) => x.value === id);
    return p ? (p.codigo ? `${p.nome} (${p.codigo})` : p.nome) : id;
  }

  removerProduto(id: string): void {
    this.produtosSelecionados.set(this.produtosSelecionados().filter((x) => x !== id));
  }

  /** Adiciona o NCM digitado (2 a 8 dígitos) e sugere os NCM dos produtos escolhidos. */
  adicionarNcm(): void {
    const d = this.form.controls.ncmEntrada.value.replace(/\D/g, '');
    if (d.length < 2 || d.length > 8) {
      this.form.controls.ncmEntrada.setErrors({ ncm: true });
      this.form.controls.ncmEntrada.markAsTouched();
      return;
    }
    if (!this.ncms().includes(d)) this.ncms.set([...this.ncms(), d]);
    this.form.controls.ncmEntrada.setValue('');
  }

  adicionarNcmDosProdutos(): void {
    const novos = this.produtosSelecionados()
      .map((id) => (this.produtos().find((p) => p.value === id)?.codigo ?? '').replace(/\D/g, ''))
      .filter((n) => n.length >= 2 && !this.ncms().includes(n));
    this.ncms.set([...this.ncms(), ...new Set(novos)]);
  }

  removerNcm(n: string): void {
    this.ncms.set(this.ncms().filter((x) => x !== n));
  }

  formatarNcm(n: string): string {
    return n.length > 6 ? `${n.slice(0, 4)}.${n.slice(4, 6)}.${n.slice(6)}` : n.length > 4 ? `${n.slice(0, 4)}.${n.slice(4)}` : n;
  }

  /** Aplica as sugestões confirmadas do OCR; país antes do órgão para o filtro do combo. */
  aplicarIa(a: AplicacaoIa<OcrResultado>): void {
    const ordem = [...a.sugestoes].sort((x, y) => (x.field === 'country' ? -1 : y.field === 'country' ? 1 : 0));
    for (const s of ordem) {
      const ctrl = this.form.get(s.field);
      if (!ctrl || !s.value) continue;
      ctrl.setValue(DATAS.has(s.field) ? parseIsoDate(s.value) : s.value);
      ctrl.markAsDirty();
    }
    if (!this.editando && a.resultado.attachment) this.anexo.set(a.resultado.attachment);
    this.avisoIa.set(`${a.sugestoes.length} campo(s) preenchido(s) pela IA. Revise antes de salvar.`);
  }

  salvar(): void {
    if (this.salvando()) return;
    this.form.markAllAsTouched();
    const v = this.form.getRawValue();
    if (v.effectiveStartDate && v.effectiveEndDate && v.effectiveEndDate < v.effectiveStartDate) {
      this.form.controls.effectiveEndDate.setErrors({ servidor: 'Fim da vigência anterior ao início' });
    }
    if (this.form.invalid) return;
    const req: RegulamentacaoEntrada = {
      officialNumber: v.officialNumber.trim(), title: v.title.trim(), description: v.description.trim() || undefined,
      country: v.country, regulatoryBodyId: v.regulatoryBodyId, category: v.category as RegulamentacaoCategoria,
      regulationType: v.regulationType as RegulamentacaoTipo, status: v.status as RegulamentacaoStatus,
      criticality: v.criticality as Criticidade, publicationDate: toIsoDate(v.publicationDate),
      effectiveStartDate: toIsoDate(v.effectiveStartDate) ?? '', effectiveEndDate: toIsoDate(v.effectiveEndDate),
      officialSource: v.officialSource.trim(), officialUrl: v.officialUrl.trim(),
      affectedProducts: this.produtosSelecionados(), affectedNcms: this.ncms(), attachment: this.anexo(),
    };
    this.salvando.set(true);
    this.erro.set(null);
    this.errosCampos.set([]);
    const chamada = this.regulamentacao
      ? this.svc.atualizar(this.regulamentacao.id, { ...req, version: this.regulamentacao.version })
      : this.svc.criar(req);
    chamada.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => { this.salvando.set(false); this.dialogRef.close(d); },
      error: (e: Error & { status?: number; errors?: unknown }) => { this.salvando.set(false); this.aplicarErros(e); },
    });
  }

  private aplicarErros(e: Error & { status?: number; errors?: unknown }): void {
    const lista = Array.isArray(e.errors) ? (e.errors as CampoErro[]) : [];
    const resumo: string[] = [];
    for (const item of lista) {
      const msg = item?.message ?? '';
      const ctrl = item?.field ? this.form.get(item.field) : null;
      if (ctrl) { ctrl.setErrors({ servidor: msg }); ctrl.markAsTouched(); }
      if (msg) resumo.push(`${this.rotulos[item.field ?? ''] ?? item.field}: ${msg}`);
    }
    if (e.status === 409 && /cadastrada/i.test(e.message ?? '')) {
      this.form.controls.officialNumber.setErrors({ servidor: e.message });
      this.form.controls.officialNumber.markAsTouched();
    }
    this.errosCampos.set(resumo);
    this.erro.set(mensagemErroRegulamentacao(e));
  }

  mensagemServidor(nome: string): string | null {
    return (this.form.get(nome)?.getError('servidor') as string | null) ?? null;
  }

  fechar(): void {
    this.dialogRef.close();
  }
}
