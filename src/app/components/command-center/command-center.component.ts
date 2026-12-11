import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, OnInit, ViewChild, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CurrencyPipe, DatePipe } from '@angular/common';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { debounceTime, finalize, interval } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginator, MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatSort, MatSortModule } from '@angular/material/sort';
import { MatTableDataSource, MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  CommandCenterHttpService, MARCO_LABEL, MarcoTimeline, OperacaoAtiva, PainelCommandCenter, RISCO_LABEL, SITUACAO_LABEL, Situacao,
} from '../../services/command-center/command-center-http.service';
import { baixarBlob } from '../../services/compliance/due-diligence-http.service';
import { HasPermissionDirective } from '../../directives/has-permission.directive';

const COR: Record<Situacao, string> = { NO_PRAZO: '#4caf50', EM_RISCO: '#ff9800', ATRASADO: '#f44336' };
const COR_RISCO: Record<string, string> = { BAIXO: '#4caf50', MEDIO: '#ff9800', ALTO: '#f44336' };

/** Command Center integrado a /bff/command-center: exportações confirmadas em andamento, sem mock. */
@Component({
  selector: 'app-command-center',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CurrencyPipe, DatePipe, ReactiveFormsModule, MatButtonModule, MatButtonToggleModule, MatCardModule, MatFormFieldModule,
    MatIconModule, MatInputModule, MatPaginatorModule, MatProgressBarModule, MatSnackBarModule, MatSortModule, MatTableModule,
    MatTooltipModule, HasPermissionDirective],
  templateUrl: './command-center.component.html',
  styleUrls: ['./command-center.component.scss', './command-center.integracao.scss'],
})
export class CommandCenterComponent implements OnInit, AfterViewInit {
  private readonly api = inject(CommandCenterHttpService);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  readonly dataSource = new MatTableDataSource<OperacaoAtiva>([]);
  readonly painel = signal<PainelCommandCenter | null>(null);
  readonly operacoes = computed(() => this.painel()?.operacoes ?? []);
  readonly selecionada = signal<OperacaoAtiva | null>(null);
  readonly timeline = signal<MarcoTimeline[]>([]);
  readonly carregando = signal(false);
  readonly carregandoTimeline = signal(false);
  readonly exportando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly atualizadoEm = signal<Date | null>(null);
  readonly visao = signal<'operacoes' | 'twin'>('operacoes');
  readonly situacoes: Situacao[] = ['NO_PRAZO', 'EM_RISCO', 'ATRASADO'];
  readonly situacaoLabel: Record<string, string | undefined> = SITUACAO_LABEL;
  readonly riscoLabel: Record<string, string | undefined> = RISCO_LABEL;
  readonly marcoLabel: Record<string, string | undefined> = MARCO_LABEL;
  readonly colunas = ['referencia', 'cliente', 'produto', 'origem', 'destino', 'situacao', 'eta', 'risco', 'valor'];
  readonly busca = new FormControl('', { nonNullable: true });
  readonly situacao = new FormControl('', { nonNullable: true });
  /** Contagem por situação sem o filtro de situação (para os botões). */
  private readonly contagem = signal<Record<string, number>>({});

  ngOnInit(): void {
    this.dataSource.sortingDataAccessor = (o, col) => {
      switch (col) {
        case 'valor': return o.valor ?? 0;
        case 'eta': return o.eta ?? '9999';
        case 'situacao': return this.situacoes.indexOf(o.situacao);
        case 'risco': return ['BAIXO', 'MEDIO', 'ALTO'].indexOf(o.risco);
        case 'origem': return `${o.origemPorto ?? ''}${o.origemPais ?? ''}`.toLowerCase();
        case 'destino': return `${o.destinoPorto ?? ''}${o.destinoPais ?? ''}`.toLowerCase();
        default: return String((o as unknown as Record<string, unknown>)[col] ?? '').toLowerCase();
      }
    };
    this.busca.valueChanges.pipe(debounceTime(350), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar());
    this.situacao.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar());
    interval(60_000).pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar(true));
    this.carregar();
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
  }

  carregar(silencioso = false): void {
    if (!silencioso) this.carregando.set(true);
    this.erro.set(null);
    const sit = this.situacao.value;
    this.api.painel(this.busca.value, sit).pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (p) => {
        this.painel.set(p);
        this.dataSource.data = p.operacoes;
        this.atualizadoEm.set(new Date());
        if (!sit) {
          const c: Record<string, number> = {};
          for (const o of p.operacoes) c[o.situacao] = (c[o.situacao] ?? 0) + 1;
          this.contagem.set(c);
        } else {
          this.contagem.set({ ...this.contagem(), [sit]: p.operacoes.length });
        }
        const sel = this.selecionada();
        const ainda = sel ? p.operacoes.find((o) => o.exportId === sel.exportId) : undefined;
        if (ainda) this.selecionada.set(ainda);
        else if (p.operacoes.length && !silencioso) this.selecionar(p.operacoes[0]);
        else if (!ainda) { this.selecionada.set(null); this.timeline.set([]); }
      },
      error: (e: Error) => { if (!silencioso) { this.painel.set(null); this.dataSource.data = []; } this.erro.set(e.message); },
    });
  }

  selecionar(op: OperacaoAtiva): void {
    this.selecionada.set(op);
    this.carregandoTimeline.set(true);
    this.api.timeline(op.exportId).pipe(finalize(() => this.carregandoTimeline.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (t) => this.timeline.set(t),
      error: (e: Error) => { this.timeline.set([]); this.snack.open(e.message, 'Fechar', { duration: 4000 }); },
    });
  }

  alternarVisao(): void { this.visao.set(this.visao() === 'operacoes' ? 'twin' : 'operacoes'); }

  porSituacao(s: Situacao): OperacaoAtiva[] { return this.operacoes().filter((o) => o.situacao === s); }

  contar(s: Situacao): number { return this.contagem()[s] ?? 0; }

  exportar(tipo: 'csv' | 'pdf'): void {
    this.exportando.set(true);
    this.api.relatorio(tipo, this.busca.value, this.situacao.value).pipe(finalize(() => this.exportando.set(false))).subscribe({
      next: (b) => baixarBlob(b, `command-center.${tipo}`),
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  cor(s: Situacao): string { return COR[s] ?? '#9e9e9e'; }
  corRisco(r: string): string { return COR_RISCO[r] ?? '#9e9e9e'; }
  local(porto: string | null, pais: string | null): string { return [porto, pais].filter((x) => !!x).join(', '); }
}
