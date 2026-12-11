import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import { MeusDashboardsHttpService, mensagemErroDashboard } from '../../../services/dashboards/meus-dashboards-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { Dashboard, MetricaCatalogo, WidgetDado } from '../../../../types/dashboards';
import { WidgetViewComponent } from '../shared/widget-view.component';

/**
 * Dashboards Compartilhados: dashboards de outros usuários do mesmo Tenant compartilhados com você, com permissão
 * Somente Leitura ou Edição. Abrir mostra os dados reais; editar e remover o compartilhamento só com Edição.
 */
@Component({
  selector: 'app-compartilhados',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, MatPaginatorModule,
    MatProgressBarModule, MatSnackBarModule, MatTableModule, MatTooltipModule, HasPermissionDirective, WidgetViewComponent],
  templateUrl: './compartilhados.component.html',
  styleUrls: ['./compartilhados.component.scss'],
})
export class CompartilhadosComponent implements OnInit {
  private readonly svc = inject(MeusDashboardsHttpService);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  readonly colunas = ['nome', 'dono', 'data', 'permissao', 'widgets', 'acoes'];
  readonly itens = signal<Dashboard[]>([]);
  readonly busca = signal('');
  readonly page = signal(0);
  readonly size = signal(10);
  readonly carregando = signal(true);
  readonly erro = signal<string | null>(null);
  readonly aberto = signal<Dashboard | null>(null);
  readonly dados = signal<Record<string, WidgetDado>>({});
  readonly carregandoDados = signal(false);
  readonly metricas = signal<Record<string, MetricaCatalogo>>({});
  readonly filtrados = computed(() => {
    const q = this.busca().trim().toLowerCase();
    return q ? this.itens().filter((d) => `${d.name} ${d.donoNome ?? ''}`.toLowerCase().includes(q)) : this.itens();
  });
  readonly pagina = computed(() => this.filtrados().slice(this.page() * this.size(), (this.page() + 1) * this.size()));

  ngOnInit(): void {
    this.svc.metricas().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => this.metricas.set(Object.fromEntries(l.map((m) => [m.metricCode, m]))), error: () => undefined,
    });
    this.carregar();
  }

  carregar(): void {
    this.carregando.set(true);
    this.svc.compartilhados().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.itens.set(l); this.carregando.set(false); this.erro.set(null); },
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroDashboard(e)); },
    });
  }

  paginar(e: PageEvent): void { this.page.set(e.pageIndex); this.size.set(e.pageSize); }

  abrir(d: Dashboard): void {
    this.aberto.set(d);
    this.carregandoDados.set(true);
    this.svc.dados(d.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.dados.set(Object.fromEntries(l.map((x) => [x.widgetId as string, x]))); this.carregandoDados.set(false); },
      error: (e) => { this.carregandoDados.set(false); this.erro.set(mensagemErroDashboard(e)); },
    });
  }

  editar(d: Dashboard): void {
    if (d.podeEditar) this.router.navigate(['/home-logged/dashboards/criar'], { queryParams: { id: d.id } });
  }

  remover(d: Dashboard): void {
    if (!d.podeEditar || !confirm(`Remover o compartilhamento de "${d.name}"? O dono continua com o dashboard.`)) return;
    this.svc.descompartilhar(d.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.snack.open('Compartilhamento removido.', 'OK', { duration: 3000 }); if (this.aberto()?.id === d.id) this.aberto.set(null); this.carregar(); },
      error: (e) => this.erro.set(mensagemErroDashboard(e)),
    });
  }

  duplicar(d: Dashboard): void {
    this.svc.duplicar(d.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.snack.open('Cópia criada em Meus Dashboards.', 'Abrir', { duration: 4000 })
        .onAction().subscribe(() => this.router.navigate(['/home-logged/dashboards/meus'])),
      error: (e) => this.erro.set(mensagemErroDashboard(e)),
    });
  }

  exportarCsv(): void {
    const linhas = [['Dashboard', 'Proprietário', 'Compartilhado em', 'Permissão', 'Widgets'],
      ...this.filtrados().map((d) => [d.name, d.donoNome ?? '', d.compartilhadoEm ?? '', d.permissao === 'EDICAO' ? 'Edição' : 'Somente Leitura', String(d.widgets.length)])];
    const csv = '\uFEFF' + linhas.map((l) => l.map((c) => this.esc(c)).join(';')).join('\r\n');
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url; a.download = 'dashboards-compartilhados.csv'; a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }

  imprimir(): void { window.print(); }

  unidade(code: string): string { return this.metricas()[code]?.unidade ?? ''; }

  private esc(v: string): string {
    const s = /^[=+\-@\t\r]/.test(v) ? `'${v}` : v;
    return /[;"\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
  }
}
