import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';

import { MeusDashboardsHttpService, mensagemErroDashboard } from '../../../services/dashboards/meus-dashboards-http.service';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { Dashboard, DashboardsKpis, MetricaCatalogo, WidgetDado } from '../../../../types/dashboards';
import { WidgetViewComponent } from '../shared/widget-view.component';

/** Meus Dashboards (Requisitos 17 e 18): KPIs, cards, abrir com dados reais, editar, compartilhar, duplicar, excluir e CSV. */
@Component({
  selector: 'app-meus-dashboards',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, MatButtonModule, MatCardModule, MatIconModule, MatMenuModule, MatProgressBarModule,
    MatSnackBarModule, MatTooltipModule, HasPermissionDirective, WidgetViewComponent],
  templateUrl: './meus-dashboards.component.html',
  styleUrls: ['./meus-dashboards.component.scss'],
})
export class MeusDashboardsComponent implements OnInit {
  private readonly svc = inject(MeusDashboardsHttpService);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  readonly kpis = signal<DashboardsKpis | null>(null);
  readonly dashboards = signal<Dashboard[]>([]);
  readonly metricas = signal<Record<string, MetricaCatalogo>>({});
  readonly selecionado = signal<Dashboard | null>(null);
  readonly dados = signal<Record<string, WidgetDado>>({});
  readonly carregandoDados = signal(false);
  readonly carregando = signal(true);
  readonly erro = signal<string | null>(null);

  ngOnInit(): void {
    this.svc.metricas().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => this.metricas.set(Object.fromEntries(l.map((m) => [m.metricCode, m]))), error: () => undefined,
    });
    this.carregar();
  }

  carregar(): void {
    this.carregando.set(true);
    this.svc.kpis().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (k) => this.kpis.set(k), error: (e) => this.falha(e) });
    this.svc.listar().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => {
        this.dashboards.set(l);
        this.carregando.set(false);
        this.erro.set(null);
        const sel = this.selecionado();
        if (sel) { const n = l.find((d) => d.id === sel.id); n ? this.abrir(n) : this.selecionado.set(null); }
      },
      error: (e) => { this.carregando.set(false); this.falha(e); },
    });
  }

  novo(): void { this.router.navigate(['/home-logged/dashboards/criar']); }
  editar(d: Dashboard, ev?: Event): void { ev?.stopPropagation(); this.router.navigate(['/home-logged/dashboards/criar'], { queryParams: { id: d.id } }); }

  abrir(d: Dashboard): void {
    this.selecionado.set(d);
    this.carregandoDados.set(true);
    this.svc.dados(d.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.dados.set(Object.fromEntries(l.map((x) => [x.widgetId as string, x]))); this.carregandoDados.set(false); },
      error: (e) => { this.carregandoDados.set(false); this.falha(e); },
    });
  }

  compartilhar(d: Dashboard, ev: Event, permissao: 'LEITURA' | 'EDICAO' | null = null): void {
    ev.stopPropagation();
    if (!d.meu) return;
    const compartilhar = permissao !== null;
    this.svc.atualizar(d.id, {
      nome: d.name, descricao: d.description ?? null, colunas: d.colunas, compartilhado: compartilhar, version: d.version,
      permissao: permissao ?? d.permissao,
      widgets: d.widgets.map((w) => ({ tipo: w.tipo, titulo: w.titulo, metricCode: w.metricCode, largura: w.largura, parametros: w.parametros ?? {} })),
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (n) => { this.snack.open(n.compartilhado ? (n.permissao === 'EDICAO' ? 'Compartilhado com edição.' : 'Compartilhado somente para leitura.') : 'Compartilhamento removido.', 'OK', { duration: 3000 }); this.carregar(); },
      error: (e) => this.falha(e),
    });
  }

  duplicar(d: Dashboard, ev: Event): void {
    ev.stopPropagation();
    this.svc.duplicar(d.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.snack.open('Dashboard duplicado.', 'OK', { duration: 3000 }); this.carregar(); }, error: (e) => this.falha(e),
    });
  }

  excluir(d: Dashboard, ev: Event): void {
    ev.stopPropagation();
    if (!confirm(`Excluir o dashboard "${d.name}"? Esta ação não pode ser desfeita.`)) return;
    this.svc.remover(d.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { if (this.selecionado()?.id === d.id) this.selecionado.set(null); this.snack.open('Dashboard excluído.', 'OK', { duration: 3000 }); this.carregar(); },
      error: (e) => this.falha(e),
    });
  }

  exportar(): void {
    this.svc.csv().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (b) => baixarBlob(b, 'meus-dashboards.csv'), error: (e) => this.falha(e) });
  }

  unidade(code: string): string { return this.metricas()[code]?.unidade ?? ''; }
  colunas(n: number): string { return n === 1 ? '1 Coluna' : `${n} Colunas`; }
  private falha(e: unknown): void { this.erro.set(mensagemErroDashboard(e)); }
}
