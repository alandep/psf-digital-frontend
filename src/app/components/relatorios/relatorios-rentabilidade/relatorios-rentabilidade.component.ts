import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, OnInit, ViewChild, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CurrencyPipe } from '@angular/common';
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
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatSort, MatSortModule } from '@angular/material/sort';
import { MatTableDataSource, MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  FiltroRentabilidade, OperacaoRentabilidade, RelatoriosOperacionaisHttpService, ResumoRentabilidade,
} from '../../../services/relatorios/relatorios-operacionais-http.service';
import { RelatorioExportacoesHttpService } from '../../../services/relatorios/relatorio-exportacoes-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { toIsoDate } from '../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';

/** Relatório de Rentabilidade integrado a /bff/relatorios/rentabilidade. Sem mock. */
@Component({
  selector: 'app-relatorios-rentabilidade',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  providers: [...PT_BR_DATE_PROVIDERS],
  imports: [CurrencyPipe, ReactiveFormsModule, MatButtonModule, MatCardModule, MatDatepickerModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatPaginatorModule, MatProgressBarModule, MatSnackBarModule, MatSortModule, MatTableModule, MatTooltipModule,
    HasPermissionDirective, RefAutocompleteComponent],
  templateUrl: './relatorios-rentabilidade.component.html',
  styleUrls: ['./relatorios-rentabilidade.component.scss', '../relatorios.integracao.scss'],
})
export class RelatoriosRentabilidadeComponent implements OnInit, AfterViewInit {
  private readonly api = inject(RelatoriosOperacionaisHttpService);
  private readonly opcoesApi = inject(RelatorioExportacoesHttpService);
  private readonly snack = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  readonly dataSource = new MatTableDataSource<OperacaoRentabilidade>([]);
  readonly resumo = signal<ResumoRentabilidade | null>(null);
  readonly paises = signal<RefOption[]>([]);
  readonly produtos = signal<RefOption[]>([]);
  readonly clientes = signal<RefOption[]>([]);
  readonly carregando = signal(false);
  readonly exportando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly total = signal(0);
  readonly colunas = ['referencia', 'cliente', 'produto', 'pais', 'receita', 'custo', 'lucro', 'margemPct', 'acimaMeta'];
  readonly blocos = [
    { tipo: 'produto', titulo: 'Margem por Produto', sub: 'Margem percentual por produto exportado', icone: 'inventory_2' },
    { tipo: 'cliente', titulo: 'Margem por Cliente', sub: 'Margem percentual por cliente', icone: 'groups' },
  ];
  readonly filtros = new FormGroup({
    q: new FormControl('', { nonNullable: true }),
    dataInicio: new FormControl<Date | null>(null),
    dataFim: new FormControl<Date | null>(null),
    pais: new FormControl('', { nonNullable: true }),
    produtoId: new FormControl('', { nonNullable: true }),
    clienteId: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.opcoesApi.opcoes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (o) => { this.paises.set(o.paises); this.produtos.set(o.produtos); this.clientes.set(o.clientes); }, error: () => undefined,
    });
    this.filtros.valueChanges.pipe(debounceTime(350), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar());
    this.carregar();
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
  }

  private filtro(): FiltroRentabilidade {
    const v = this.filtros.getRawValue();
    return { ...v, dataInicio: toIsoDate(v.dataInicio), dataFim: toIsoDate(v.dataFim) };
  }

  carregar(): void {
    const f = this.filtro();
    this.carregando.set(true);
    this.erro.set(null);
    this.api.rentResumo(f).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (r) => this.resumo.set(r), error: () => this.resumo.set(null) });
    this.api.rentOperacoes(f).pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.dataSource.data = l; this.total.set(l.length); },
      error: (e: Error) => { this.dataSource.data = []; this.total.set(0); this.erro.set(e.message); },
    });
  }

  limpar(): void { this.filtros.reset({ q: '', dataInicio: null, dataFim: null, pais: '', produtoId: '', clienteId: '' }); }

  exportar(tipo: 'pdf' | 'xlsx'): void {
    this.exportando.set(true);
    this.api.arquivo('rentabilidade', tipo, { ...this.filtro() }).pipe(finalize(() => this.exportando.set(false))).subscribe({
      next: (b) => baixarBlob(b, `relatorio-rentabilidade.${tipo}`),
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  abrir(o: OperacaoRentabilidade): void { this.router.navigate(['/home-logged/exportacao/detalhes', o.id]); }

  classe(m: number | null): string {
    const meta = this.resumo()?.metaMargem ?? 15;
    return m === null ? '' : m >= meta ? 'margin-good' : m >= meta / 2 ? 'margin-warning' : 'margin-danger';
  }

  largura(m: number | null): number {
    const max = Math.max(1, ...[...(this.resumo()?.porProduto ?? []), ...(this.resumo()?.porCliente ?? [])].map((g) => Math.abs(g.margemPct ?? 0)));
    return m === null ? 0 : Math.max(1, (Math.abs(m) / max) * 100);
  }
}
