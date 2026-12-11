import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, OnInit, ViewChild, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CurrencyPipe, DatePipe, DecimalPipe } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { debounceTime, finalize } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginator, MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatSort, MatSortModule } from '@angular/material/sort';
import { MatTableDataSource, MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  FiltroRelatorio, LinhaRelatorio, RelatorioExportacoesHttpService, ResumoRelatorio, STATUS_RELATORIO_LABEL,
} from '../../../services/relatorios/relatorio-exportacoes-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { toIsoDate } from '../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';

const CLASSE_STATUS: Record<string, string> = {
  RASCUNHO: 'status-rascunho', AGUARDANDO_EMBARQUE: 'status-aguardando', EMBARCADO: 'status-embarcado',
  EM_TRANSITO: 'status-transito', ENTREGUE: 'status-entregue',
};

/** Relatório de Exportações integrado a /bff/relatorios/exportacoes (PDF e Excel gerados no servidor). Sem mock. */
@Component({
  selector: 'app-relatorios-exportacoes',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  providers: [...PT_BR_DATE_PROVIDERS],
  imports: [CurrencyPipe, DatePipe, DecimalPipe, ReactiveFormsModule, MatButtonModule, MatCardModule, MatDatepickerModule,
    MatFormFieldModule, MatIconModule, MatInputModule, MatPaginatorModule, MatProgressBarModule, MatSelectModule, MatSnackBarModule,
    MatSortModule, MatTableModule, MatTooltipModule, HasPermissionDirective, RefAutocompleteComponent],
  templateUrl: './relatorios-exportacoes.component.html',
  styleUrls: ['./relatorios-exportacoes.component.scss', './relatorios-exportacoes.integracao.scss'],
})
export class RelatoriosExportacoesComponent implements OnInit, AfterViewInit {
  private readonly api = inject(RelatorioExportacoesHttpService);
  private readonly snack = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  readonly dataSource = new MatTableDataSource<LinhaRelatorio>([]);
  readonly resumo = signal<ResumoRelatorio | null>(null);
  readonly paises = signal<RefOption[]>([]);
  readonly produtos = signal<RefOption[]>([]);
  readonly clientes = signal<RefOption[]>([]);
  readonly carregando = signal(false);
  readonly exportando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly total = signal(0);
  readonly stLabel: Record<string, string | undefined> = STATUS_RELATORIO_LABEL;
  readonly statuses = Object.keys(STATUS_RELATORIO_LABEL);
  readonly colunas = ['referencia', 'cliente', 'pais', 'produto', 'quantidade', 'valor', 'incoterm', 'porto', 'dataEmbarque',
    'status', 'margemPct', 'due'];

  readonly filtros = new FormGroup({
    q: new FormControl('', { nonNullable: true }),
    dataInicio: new FormControl<Date | null>(null),
    dataFim: new FormControl<Date | null>(null),
    pais: new FormControl('', { nonNullable: true }),
    produtoId: new FormControl('', { nonNullable: true }),
    clienteId: new FormControl('', { nonNullable: true }),
    status: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.dataSource.sortingDataAccessor = (x, col) => {
      const v = (x as unknown as Record<string, unknown>)[col];
      return typeof v === 'number' ? v : String(v ?? '').toLowerCase();
    };
    this.api.opcoes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (o) => { this.paises.set(o.paises); this.produtos.set(o.produtos); this.clientes.set(o.clientes); },
      error: () => undefined,
    });
    this.filtros.valueChanges.pipe(debounceTime(350), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar());
    this.carregar();
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
  }

  private filtro(): FiltroRelatorio {
    const v = this.filtros.getRawValue();
    return { q: v.q, dataInicio: toIsoDate(v.dataInicio), dataFim: toIsoDate(v.dataFim), pais: v.pais, produtoId: v.produtoId,
      clienteId: v.clienteId, status: v.status };
  }

  carregar(): void {
    const f = this.filtro();
    this.carregando.set(true);
    this.erro.set(null);
    this.api.resumo(f).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (r) => this.resumo.set(r), error: () => this.resumo.set(null) });
    this.api.listar(f).pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.dataSource.data = l; this.total.set(l.length); },
      error: (e: Error) => { this.dataSource.data = []; this.total.set(0); this.erro.set(e.message); },
    });
  }

  limpar(): void { this.filtros.reset({ q: '', dataInicio: null, dataFim: null, pais: '', produtoId: '', clienteId: '', status: '' }); }

  exportar(tipo: 'pdf' | 'xlsx'): void {
    this.exportando.set(true);
    this.api.arquivo(tipo, this.filtro()).pipe(finalize(() => this.exportando.set(false))).subscribe({
      next: (b) => baixarBlob(b, `relatorio-exportacoes.${tipo}`),
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  abrir(x: LinhaRelatorio): void { this.router.navigate(['/home-logged/exportacao/detalhes', x.id]); }

  crescimento(v: number | null | undefined): string { return v === null || v === undefined ? '—' : (v > 0 ? '+' : '') + v + '%'; }

  classeStatus(s: string): string { return CLASSE_STATUS[s] ?? ''; }

  classeMargem(m: number): string { return m >= 20 ? 'margin-high' : m >= 10 ? 'margin-medium' : 'margin-low'; }
}
