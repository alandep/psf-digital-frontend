import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, OnInit, ViewChild, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Clipboard, ClipboardModule } from '@angular/cdk/clipboard';
import { debounceTime, finalize } from 'rxjs';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableDataSource, MatTableModule } from '@angular/material/table';
import { MatPaginator, MatPaginatorModule } from '@angular/material/paginator';
import { MatSort, MatSortModule } from '@angular/material/sort';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatMenuModule } from '@angular/material/menu';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import {
  AutomacaoHttpService, CATEGORIA_LABEL, GATILHO_LABEL, Gatilho, PRIORIDADE_LABEL, Regra, RegrasKpis,
  STATUS_EXEC_LABEL, STATUS_REGRA_LABEL, StatusRegra,
} from '../../../services/automacao/automacao-http.service';

const PESO_PRIORIDADE: Record<string, number> = { CRITICA: 4, ALTA: 3, MEDIA: 2, BAIXA: 1 };

/** Regras de automação do tenant, integradas a /bff/automacao. Sem mock. */
@Component({
  selector: 'app-regras-ativas',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    DatePipe, ReactiveFormsModule, ClipboardModule, MatCardModule, MatButtonModule, MatIconModule, MatTableModule,
    MatPaginatorModule, MatSortModule, MatFormFieldModule, MatInputModule, MatSelectModule, MatSnackBarModule,
    MatProgressBarModule, MatTooltipModule, MatMenuModule, HasPermissionDirective,
  ],
  templateUrl: './regras-ativas.component.html',
  styleUrls: ['./regras-ativas.component.scss'],
})
export class RegrasAtivasComponent implements OnInit, AfterViewInit {
  private readonly api = inject(AutomacaoHttpService);
  private readonly fb = inject(FormBuilder);
  private readonly snack = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly clipboard = inject(Clipboard);
  private readonly destroyRef = inject(DestroyRef);

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  readonly dataSource = new MatTableDataSource<Regra>([]);
  readonly kpis = signal<RegrasKpis | null>(null);
  readonly carregando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly total = signal(0);
  readonly ocupado = signal<string | null>(null);
  readonly categorias = signal<string[]>(Object.keys(CATEGORIA_LABEL));
  readonly token = signal<{ regra: string; url: string; token: string } | null>(null);

  readonly gatilhos: Gatilho[] = ['AGENDAMENTO', 'EVENTO', 'CONDICAO', 'WEBHOOK'];
  readonly statuses: StatusRegra[] = ['ATIVA', 'PAUSADA', 'ERRO'];
  readonly catLabel: Record<string, string | undefined> = CATEGORIA_LABEL;
  readonly gatLabel: Record<string, string | undefined> = GATILHO_LABEL;
  readonly prioLabel: Record<string, string | undefined> = PRIORIDADE_LABEL;
  readonly statusLabel: Record<string, string | undefined> = STATUS_REGRA_LABEL;
  readonly colunas = ['nome', 'categoria', 'gatilho', 'status', 'condicao', 'acao', 'ultimaExecucao', 'totalExecucoes',
    'taxaSucesso', 'prioridade', 'acoes'];

  readonly filtros = this.fb.nonNullable.group({ q: '', categoria: '', gatilho: '', status: '' });

  ngOnInit(): void {
    this.dataSource.sortingDataAccessor = (r, col) => {
      switch (col) {
        case 'prioridade': return PESO_PRIORIDADE[r.prioridade] ?? 0;
        case 'ultimaExecucao': return r.ultimaExecucao ? Date.parse(r.ultimaExecucao) : 0;
        case 'taxaSucesso': return r.taxaSucesso ?? -1;
        case 'gatilho': return r.gatilho.tipo;
        case 'nome': return r.nome.toLowerCase();
        default: return String((r as unknown as Record<string, unknown>)[col] ?? '');
      }
    };
    this.api.catalogo().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (c) => { if (c.categorias?.length) this.categorias.set(c.categorias); },
      error: () => { /* mantém categorias padrão */ },
    });
    this.filtros.valueChanges.pipe(debounceTime(300), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregarRegras());
    this.carregar();
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
  }

  carregar(): void {
    this.api.kpis().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (k) => this.kpis.set(k),
      error: () => this.kpis.set(null),
    });
    this.carregarRegras();
  }

  private carregarRegras(): void {
    this.carregando.set(true);
    this.erro.set(null);
    this.api.regras(this.filtros.getRawValue())
      .pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (r) => { this.dataSource.data = r; this.total.set(r.length); },
        error: (e: Error) => { this.dataSource.data = []; this.total.set(0); this.erro.set(e.message); },
      });
  }

  limpar(): void { this.filtros.reset(); }

  novaRegra(): void { this.router.navigate(['/home-logged/automacao/criar-regra']); }

  editar(r: Regra): void { this.router.navigate(['/home-logged/automacao/criar-regra'], { queryParams: { id: r.id } }); }

  verHistorico(r: Regra): void { this.router.navigate(['/home-logged/automacao/historico'], { queryParams: { regraId: r.id } }); }

  alternar(r: Regra): void {
    const novo = r.status === 'ATIVA' ? 'PAUSADA' : 'ATIVA';
    this.ocupado.set(r.id);
    this.api.status(r.id, novo).pipe(finalize(() => this.ocupado.set(null))).subscribe({
      next: (atual) => {
        this.substituir(atual);
        this.snack.open(`Regra "${r.nome}" ${novo === 'ATIVA' ? 'ativada' : 'pausada'}.`, 'OK', { duration: 3000 });
        this.api.kpis().subscribe({ next: (k) => this.kpis.set(k), error: () => undefined });
      },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  executar(r: Regra): void {
    this.ocupado.set(r.id);
    this.api.executar(r.id).pipe(finalize(() => this.ocupado.set(null))).subscribe({
      next: (res) => {
        const st = STATUS_EXEC_LABEL[res.status] ?? res.status;
        const det = res.erro ? ` Erro: ${res.erro}` : res.resumo ? ` ${res.resumo}` : '';
        this.snack.open(`Execução: ${st} (${res.entidades} caso(s)).${det}`, 'OK', { duration: 7000 });
        this.carregar();
      },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  gerarToken(r: Regra): void {
    if (r.webhookConfigurado && !confirm(`Gerar um novo token para "${r.nome}"? O token atual deixa de funcionar.`)) return;
    this.ocupado.set(r.id);
    this.api.novoToken(r.id).pipe(finalize(() => this.ocupado.set(null))).subscribe({
      next: (t) => {
        this.token.set({ regra: r.nome, url: t.webhookUrl, token: t.webhookToken });
        this.carregarRegras();
      },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  copiar(texto: string): void {
    this.clipboard.copy(texto);
    this.snack.open('Copiado para a área de transferência.', 'OK', { duration: 2000 });
  }

  remover(r: Regra): void {
    if (!confirm(`Excluir a regra "${r.nome}"? O histórico de execuções também será removido.`)) return;
    this.ocupado.set(r.id);
    this.api.remover(r.id).pipe(finalize(() => this.ocupado.set(null))).subscribe({
      next: () => { this.snack.open('Regra excluída.', 'OK', { duration: 3000 }); this.carregar(); },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  classeTaxa(t: number | null): string {
    if (t === null) return '';
    return t >= 95 ? 'rate-high' : t >= 80 ? 'rate-medium' : 'rate-low';
  }

  private substituir(r: Regra): void {
    this.dataSource.data = this.dataSource.data.map((x) => (x.id === r.id ? r : x));
  }
}
