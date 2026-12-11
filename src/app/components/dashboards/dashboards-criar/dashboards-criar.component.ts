import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { CdkDragDrop, DragDropModule, moveItemInArray } from '@angular/cdk/drag-drop';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatChipsModule } from '@angular/material/chips';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';

import { MeusDashboardsHttpService, mensagemErroDashboard } from '../../../services/dashboards/meus-dashboards-http.service';
import { RegulamentacoesHttpService } from '../../../services/compliance/regulamentacoes-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { parseIsoDate, toIsoDate } from '../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import {
  ExemploDashboard, GRUPO_LABEL, GrupoMetrica, MetricaCatalogo, RascunhoDashboard, TIPO_WIDGET_ICONE, TIPO_WIDGET_LABEL,
  TipoWidget, WidgetDado, WidgetParametros,
} from '../../../../types/dashboards';
import { WidgetViewComponent } from '../shared/widget-view.component';

/** Widget em edição no construtor; `chave` local estável para o drag & drop e a pré-visualização. */
interface WidgetEdicao {
  chave: number;
  tipo: TipoWidget;
  titulo: string;
  metricCode: string;
  largura: 1 | 2 | 3;
  parametros: WidgetParametros;
}

let SEQ = 1;

/**
 * Criar Dashboard Personalizado (Requisitos 15, 16 e 33): catálogo fechado de métricas reais, construtor com
 * arrastar e soltar, pré-visualização com dados do BFF, console de IA (Vertex AI) com 5 exemplos didáticos e
 * gravação por Tenant. Abre em edição com `?id=`.
 */
@Component({
  selector: 'app-dashboards-criar',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, ReactiveFormsModule, DragDropModule, MatButtonModule, MatButtonToggleModule, MatChipsModule,
    MatDatepickerModule, MatExpansionModule, MatFormFieldModule, MatIconModule, MatInputModule, MatProgressBarModule,
    MatSelectModule, MatSlideToggleModule, MatSnackBarModule, MatTooltipModule, RefAutocompleteComponent, WidgetViewComponent],
  providers: PT_BR_DATE_PROVIDERS,
  templateUrl: './dashboards-criar.component.html',
  styleUrls: ['./dashboards-criar.component.scss'],
})
export class DashboardsCriarComponent implements OnInit {
  private readonly svc = inject(MeusDashboardsHttpService);
  private readonly refs = inject(RegulamentacoesHttpService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  readonly tipoLabel = TIPO_WIDGET_LABEL;
  readonly tipoIcone = TIPO_WIDGET_ICONE;
  readonly metricas = signal<MetricaCatalogo[]>([]);
  readonly grupos = computed(() => {
    const m = new Map<GrupoMetrica, MetricaCatalogo[]>();
    for (const x of this.metricas()) m.set(x.grupo, [...(m.get(x.grupo) ?? []), x]);
    return [...m.entries()].map(([g, l]) => ({ grupo: g, label: GRUPO_LABEL[g], metricas: l }));
  });
  readonly exemplos = signal<ExemploDashboard[]>([]);
  readonly paises = signal<RefOption[]>([]);
  readonly widgets = signal<WidgetEdicao[]>([]);
  readonly dados = signal<Record<number, WidgetDado | undefined>>({});
  readonly carregandoDados = signal<Set<number>>(new Set());
  readonly editando = signal<number | null>(null);
  readonly prompt = signal('');
  readonly gerando = signal(false);
  readonly avisosIa = signal<string[]>([]);
  readonly origemIa = signal<string | null>(null);
  readonly salvando = signal(false);
  readonly carregando = signal(true);
  readonly erro = signal<string | null>(null);
  readonly tela = signal(false);
  private dashboardId: string | null = null;
  private version: number | undefined;

  readonly form = new FormGroup({
    nome: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(80)] }),
    descricao: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(300)] }),
    colunas: new FormControl<1 | 2 | 3>(2, { nonNullable: true }),
    compartilhado: new FormControl(false, { nonNullable: true }),
    permissao: new FormControl<'LEITURA' | 'EDICAO'>('LEITURA', { nonNullable: true }),
  });
  donoEdita = true;

  ngOnInit(): void {
    this.svc.metricas().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (m) => { this.metricas.set(m); this.carregando.set(false); this.abrirSeEdicao(); },
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroDashboard(e)); },
    });
    this.svc.exemplos().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => this.exemplos.set(l), error: () => undefined });
    this.refs.paises().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => this.paises.set(l), error: () => undefined });
  }

  private abrirSeEdicao(): void {
    const id = this.route.snapshot.queryParamMap.get('id');
    if (!id) return;
    this.carregando.set(true);
    this.svc.obter(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => {
        this.carregando.set(false);
        if (!d.podeEditar) { this.erro.set('Este dashboard está compartilhado somente para leitura. Use "Duplicar" em Meus Dashboards.'); return; }
        this.donoEdita = d.meu;
        this.dashboardId = d.id;
        this.version = d.version;
        this.form.patchValue({ nome: d.name, descricao: d.description ?? '', colunas: d.colunas, compartilhado: d.compartilhado, permissao: d.permissao });
        this.definirWidgets(d.widgets.map((w) => ({ tipo: w.tipo, titulo: w.titulo, metricCode: w.metricCode, largura: w.largura, parametros: w.parametros ?? {} })));
      },
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroDashboard(e)); },
    });
  }

  metrica(code: string): MetricaCatalogo | undefined {
    return this.metricas().find((m) => m.metricCode === code);
  }

  adicionar(m: MetricaCatalogo): void {
    const w: WidgetEdicao = { chave: SEQ++, tipo: m.tiposCompativeis[0], titulo: m.rotulo, metricCode: m.metricCode, largura: 1, parametros: {} };
    this.widgets.set([...this.widgets(), w]);
    this.carregarDado(w);
  }

  remover(w: WidgetEdicao): void {
    this.widgets.set(this.widgets().filter((x) => x.chave !== w.chave));
    if (this.editando() === w.chave) this.editando.set(null);
  }

  soltar(ev: CdkDragDrop<WidgetEdicao[]>): void {
    const l = [...this.widgets()];
    moveItemInArray(l, ev.previousIndex, ev.currentIndex);
    this.widgets.set(l);
  }

  atualizar(w: WidgetEdicao, patch: Partial<WidgetEdicao>, recarregar = false): void {
    this.widgets.set(this.widgets().map((x) => (x.chave === w.chave ? { ...x, ...patch } : x)));
    if (recarregar) this.carregarDado({ ...w, ...patch });
  }

  parametro(w: WidgetEdicao, chave: keyof WidgetParametros, valor: string | Date | null): void {
    const v = valor instanceof Date ? toIsoDate(valor) : valor;
    const p = { ...w.parametros } as Record<string, string | undefined>;
    if (v) p[chave] = v; else delete p[chave];
    this.atualizar(w, { parametros: p as WidgetParametros }, true);
  }

  data(iso?: string): Date | null { return parseIsoDate(iso ?? null); }
  aceita(w: WidgetEdicao, p: string): boolean { return !!this.metrica(w.metricCode)?.parametros.includes(p); }

  carregarDado(w: WidgetEdicao): void {
    const c = new Set(this.carregandoDados()); c.add(w.chave); this.carregandoDados.set(c);
    this.svc.preview(w.metricCode, w.parametros).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => this.fimDado(w.chave, d),
      error: (e) => this.fimDado(w.chave, { valor: null, variacaoPercentual: null, serie: [], semDados: mensagemErroDashboard(e) }),
    });
  }

  private fimDado(chave: number, d: WidgetDado): void {
    this.dados.set({ ...this.dados(), [chave]: d });
    const c = new Set(this.carregandoDados()); c.delete(chave); this.carregandoDados.set(c);
  }

  recarregarTudo(): void { this.widgets().forEach((w) => this.carregarDado(w)); }

  private definirWidgets(ws: Omit<WidgetEdicao, 'chave'>[]): void {
    const l = ws.map((w) => ({ ...w, chave: SEQ++ }));
    this.widgets.set(l);
    this.dados.set({});
    l.forEach((w) => this.carregarDado(w));
  }

  // --- Console de IA ---
  usarExemplo(e: ExemploDashboard): void {
    this.prompt.set(e.prompt);
    this.aplicarRascunho(e.rascunho);
  }

  gerar(): void {
    const p = this.prompt().trim();
    if (p.length < 5 || this.gerando()) return;
    this.gerando.set(true);
    this.erro.set(null);
    this.svc.gerar(p).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => { this.gerando.set(false); this.aplicarRascunho(r); },
      error: (e) => { this.gerando.set(false); this.erro.set(mensagemErroDashboard(e)); },
    });
  }

  private aplicarRascunho(r: RascunhoDashboard): void {
    if (!this.form.controls.nome.value.trim()) this.form.controls.nome.setValue(r.nome);
    if (!this.form.controls.descricao.value.trim()) this.form.controls.descricao.setValue(r.descricao ?? '');
    this.form.controls.colunas.setValue(r.colunas);
    this.definirWidgets(r.widgets.map((w) => ({ ...w, parametros: w.parametros ?? {} })));
    this.origemIa.set(r.origem);
    this.avisosIa.set(r.avisos ?? []);
  }

  limpar(): void {
    this.widgets.set([]);
    this.dados.set({});
    this.avisosIa.set([]);
    this.origemIa.set(null);
  }

  salvar(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.salvando()) return;
    if (this.widgets().length === 0) { this.erro.set('Adicione ao menos um widget.'); return; }
    const v = this.form.getRawValue();
    const req = {
      nome: v.nome.trim(), descricao: v.descricao.trim() || null, colunas: v.colunas, compartilhado: v.compartilhado, permissao: v.permissao,
      widgets: this.widgets().map((w) => ({ tipo: w.tipo, titulo: w.titulo, metricCode: w.metricCode, largura: w.largura, parametros: w.parametros })),
      version: this.version,
    };
    this.salvando.set(true);
    this.erro.set(null);
    const obs = this.dashboardId ? this.svc.atualizar(this.dashboardId, req) : this.svc.criar(req);
    obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.salvando.set(false); this.snack.open('Dashboard salvo.', 'OK', { duration: 3000 }); this.router.navigate(['/home-logged/dashboards/meus']); },
      error: (e) => { this.salvando.set(false); this.erro.set(mensagemErroDashboard(e)); },
    });
  }

  span(w: WidgetEdicao): number { return Math.min(w.largura, this.form.controls.colunas.value); }
}
