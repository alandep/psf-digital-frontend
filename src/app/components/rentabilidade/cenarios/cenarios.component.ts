import { Component, OnInit, OnDestroy, ViewChild, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { Subject, takeUntil, debounceTime, distinctUntilChanged } from 'rxjs';

// Angular Material
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule, MatTableDataSource } from '@angular/material/table';
import { MatPaginatorModule, MatPaginator } from '@angular/material/paginator';
import { MatSortModule, MatSort } from '@angular/material/sort';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBarModule, MatSnackBar } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';

// Services and Types
import { SimuladorHttpService } from '../../../services/rentabilidade/simulador-http.service';
import {
  ConfirmarAcaoDialogComponent,
  ConfirmDialogData
} from '../../admin/usuarios/confirmar-acao-dialog/confirmar-acao-dialog.component';
import { Cenario, CenarioComparison, CenariosMetrics, CenarioTipo } from '../../../../types/rentabilidade-cenarios';
import { NovoCenarioDialogComponent } from './novo-cenario-dialog/novo-cenario-dialog.component';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';

@Component({
  selector: 'app-cenarios',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatCardModule,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    MatPaginatorModule,
    MatSortModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatSnackBarModule,
    MatProgressBarModule,
    MatTooltipModule,
    MatChipsModule,
    MatDialogModule,
    HasPermissionDirective
  ],
  templateUrl: './cenarios.component.html',
  styleUrls: ['./cenarios.component.scss']
})
export class CenariosComponent implements OnInit, OnDestroy {

  private cenariosService = inject(SimuladorHttpService);
  /** Produto e destino do grupo comparado (cenário mais recente). */
  grupoComparado = '';
  private fb = inject(FormBuilder);
  private snackBar = inject(MatSnackBar);
  private dialog = inject(MatDialog);
  private destroy$ = new Subject<void>();

  @ViewChild('cenariosPaginator') cenariosPaginator!: MatPaginator;
  @ViewChild('cenariosSort') cenariosSort!: MatSort;

  dataSource = new MatTableDataSource<Cenario>([]);
  metrics: CenariosMetrics = {
    totalCenarios: 0, cenariosAtivos: 0, melhorMargem: 0,
    piorMargem: 0, margemMedia: 0, variacaoCambial: 0
  };
  comparisons: CenarioComparison[] = [];
  filterForm!: FormGroup;
  isLoading = false;

  displayedColumns: string[] = [
    'name', 'tipo', 'product', 'country', 'volume', 'exchangeRate',
    'margin', 'marginPercent', 'revenue', 'riskLevel', 'createdAt', 'createdBy', 'actions'
  ];

  ngOnInit(): void {
    this.initForm();
    this.loadData();
    this.setupFilterListeners();
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  private initForm(): void {
    this.filterForm = this.fb.group({
      searchText: [''],
      tipo: [''],
      product: ['']
    });
  }

  private setupFilterListeners(): void {
    this.filterForm.valueChanges
      .pipe(
        takeUntil(this.destroy$),
        debounceTime(300),
        distinctUntilChanged()
      )
      .subscribe(() => this.applyFilters());
  }

  private loadData(): void {
    this.isLoading = true;
    this.cenariosService.painelCenarios()
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (p) => {
          this.metrics = p;
          this.comparisons = p.comparacao ?? [];
          this.grupoComparado = p.grupo ?? '';
        },
        error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
      });
    this.cenariosService.cenarios()
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (cenarios) => {
          this.dataSource.data = cenarios;
          setTimeout(() => {
            this.dataSource.paginator = this.cenariosPaginator;
            this.dataSource.sort = this.cenariosSort;
          });
          this.isLoading = false;
        },
        error: (e: Error) => {
          this.isLoading = false;
          this.snackBar.open(e.message, 'Fechar', { duration: 5000 });
        }
      });
  }

  applyFilters(): void {
    const { searchText, tipo, product } = this.filterForm.value;

    this.dataSource.filterPredicate = (data: Cenario, filter: string) => {
      const filterObj = JSON.parse(filter);
      let match = true;

      if (filterObj.searchText) {
        const search = filterObj.searchText.toLowerCase();
        match = match && (
          data.name.toLowerCase().includes(search) ||
          data.product.toLowerCase().includes(search) ||
          data.country.toLowerCase().includes(search) ||
          data.createdBy.toLowerCase().includes(search)
        );
      }
      if (filterObj.tipo) {
        match = match && data.tipo === filterObj.tipo;
      }
      if (filterObj.product) {
        match = match && data.product === filterObj.product;
      }

      return match;
    };

    this.dataSource.filter = JSON.stringify({ searchText, tipo, product });
  }

  clearFilters(): void {
    this.filterForm.reset({ searchText: '', tipo: '', product: '' });
  }

  novoCenario(): void {
    this.abrirDialogo();
  }

  editarCenario(c: Cenario): void {
    this.abrirDialogo(c);
  }

  private abrirDialogo(cenario?: Cenario): void {
    this.dialog
      .open(NovoCenarioDialogComponent, {
        width: '720px',
        maxWidth: '95vw',
        maxHeight: '92vh',
        autoFocus: false,
        panelClass: 'novo-cenario-dialog-panel',
        data: { cenario }
      })
      .afterClosed()
      .pipe(takeUntil(this.destroy$))
      .subscribe((r: Cenario | null) => {
        if (r) {
          this.snackBar.open(cenario ? 'Cenário atualizado.' : 'Cenário criado.', 'OK', { duration: 3000 });
          this.loadData();
        }
      });
  }

  excluirCenario(c: Cenario): void {
    const data: ConfirmDialogData = {
      title: 'Excluir cenário',
      message: `Excluir o cenário ${c.name}?`,
      icon: 'delete',
      iconColor: '#f44336',
      confirmText: 'Excluir',
      confirmColor: 'warn'
    };
    this.dialog.open(ConfirmarAcaoDialogComponent, { width: '420px', data }).afterClosed().subscribe((ok: boolean) => {
      if (!ok) return;
      this.cenariosService.excluirCenario(c.id).subscribe({
        next: () => {
          this.snackBar.open('Cenário excluído.', 'OK', { duration: 3000 });
          this.loadData();
        },
        error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
      });
    });
  }

  getTipoClass(tipo: CenarioTipo): string {
    switch (tipo) {
      case 'OTIMISTA': return 'tipo-otimista';
      case 'BASE': return 'tipo-base';
      case 'CONSERVADOR': return 'tipo-conservador';
      case 'ADVERSO': return 'tipo-adverso';
      default: return '';
    }
  }

  getRiskClass(riskLevel: string): string {
    switch (riskLevel) {
      case 'Baixo': return 'risk-baixo';
      case 'Médio': return 'risk-medio';
      case 'Alto': return 'risk-alto';
      case 'Crítico': return 'risk-critico';
      default: return '';
    }
  }

  getComparisonCellClass(metric: string, tipo: string): string {
    if (metric === 'Nível de Risco') {
      switch (tipo) {
        case 'otimista': return 'cell-success';
        case 'base': return 'cell-info';
        case 'conservador': return 'cell-warning';
        case 'adverso': return 'cell-danger';
        default: return '';
      }
    }
    if (metric.includes('Margem')) {
      switch (tipo) {
        case 'otimista': return 'cell-success';
        case 'base': return 'cell-info';
        case 'conservador': return 'cell-warning';
        case 'adverso': return 'cell-danger';
        default: return '';
      }
    }
    return '';
  }

  formatComparisonValue(value: number | null, unit: string): string {
    if (value === null || value === undefined) {
      return '—';
    }
    if (/^[A-Z]{3}$/.test(unit) && unit !== 'BRL') {
      return unit + ' ' + Number(value).toLocaleString('pt-BR', { maximumFractionDigits: 0 });
    }
    if (unit === '%') {
      return value + '%';
    }
    if (unit === 'BRL') {
      return 'R$ ' + Number(value).toFixed(4);
    }
    if (unit === 'nível') {
      const levels = ['', 'Baixo', 'Médio', 'Alto', 'Crítico'];
      return levels[value] || '';
    }
    return value.toLocaleString('pt-BR');
  }

  getUniqueProducts(): string[] {
    const products = this.dataSource.data.map(c => c.product);
    return [...new Set(products)];
  }
}
