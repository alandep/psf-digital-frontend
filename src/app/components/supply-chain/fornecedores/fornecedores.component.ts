import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, OnInit, ViewChild, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { debounceTime, finalize } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatPaginator, MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatSort, MatSortModule } from '@angular/material/sort';
import { MatTableDataSource, MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  CATEGORIA_FORNECEDOR_LABEL, CategoriaFornecedor, Fornecedor, FornecedoresHttpService, FornecedoresKpis,
  STATUS_FORNECEDOR_LABEL, StatusFornecedor,
} from '../../../services/supply-chain/fornecedores-http.service';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { NovoFornecedorDialogComponent } from '../dialogs/novo-fornecedor-dialog.component';
import { SupplierDetailDialogComponent } from './supplier-detail-dialog/supplier-detail-dialog.component';

const CAT_CLASSE: Record<CategoriaFornecedor, string> = {
  MATERIA_PRIMA: 'cat-raw-material', EMBALAGEM: 'cat-packaging', LOGISTICA: 'cat-logistics', EQUIPAMENTOS: 'cat-equipment',
  SERVICOS: 'cat-services', INSUMOS_AGRICOLAS: 'cat-raw-material', OUTRO: 'cat-equipment',
};
const ST_CLASSE: Record<StatusFornecedor, string> = {
  QUALIFICADO: 'status-qualified', PENDENTE: 'status-pending', CONDICIONAL: 'status-conditional',
  REPROVADO: 'status-disqualified', BLOQUEADO: 'status-disqualified',
};

/** Gestão de Fornecedores integrada a /bff/supply-chain/fornecedores. Sem mock. */
@Component({
  selector: 'app-fornecedores',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, ReactiveFormsModule, MatButtonModule, MatCardModule, MatDialogModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatMenuModule, MatPaginatorModule, MatProgressBarModule, MatSelectModule, MatSnackBarModule, MatSortModule,
    MatTableModule, MatTooltipModule, HasPermissionDirective],
  templateUrl: './fornecedores.component.html',
  styleUrls: ['./fornecedores.component.scss', './fornecedores.integracao.scss'],
})
export class FornecedoresComponent implements OnInit, AfterViewInit {
  private readonly api = inject(FornecedoresHttpService);
  private readonly fb = inject(FormBuilder);
  private readonly snack = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  private readonly destroyRef = inject(DestroyRef);

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  readonly dataSource = new MatTableDataSource<Fornecedor>([]);
  readonly kpis = signal<FornecedoresKpis | null>(null);
  readonly carregando = signal(false);
  readonly exportando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly total = signal(0);
  readonly catLabel: Record<string, string | undefined> = CATEGORIA_FORNECEDOR_LABEL;
  readonly stLabel: Record<string, string | undefined> = STATUS_FORNECEDOR_LABEL;
  readonly categorias = Object.keys(CATEGORIA_FORNECEDOR_LABEL) as CategoriaFornecedor[];
  readonly statuses = Object.keys(STATUS_FORNECEDOR_LABEL) as StatusFornecedor[];
  readonly colunas = ['razaoSocial', 'pais', 'categoria', 'scoreRisco', 'status', 'performanceEntrega', 'ultimaAuditoria', 'contratosAtivos'];
  readonly filtros = this.fb.nonNullable.group({ q: '', categoria: '', status: '' });

  ngOnInit(): void {
    this.dataSource.sortingDataAccessor = (f, col) => {
      switch (col) {
        case 'scoreRisco': return f.scoreRisco;
        case 'performanceEntrega': return f.performanceEntrega ?? -1;
        case 'contratosAtivos': return f.contratosAtivos;
        case 'ultimaAuditoria': return f.ultimaAuditoria ?? '';
        default: return String((f as unknown as Record<string, unknown>)[col] ?? '').toLowerCase();
      }
    };
    this.filtros.valueChanges.pipe(debounceTime(300), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar());
    this.carregar();
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
  }

  carregar(): void {
    const f = this.filtros.getRawValue();
    this.carregando.set(true);
    this.erro.set(null);
    this.api.kpis(f).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (k) => this.kpis.set(k), error: () => this.kpis.set(null) });
    this.api.listar(f).pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.dataSource.data = l; this.total.set(l.length); },
      error: (e: Error) => { this.dataSource.data = []; this.total.set(0); this.erro.set(e.message); },
    });
  }

  limpar(): void { this.filtros.reset(); }

  novo(): void { this.editar(); }

  private editar(f?: Fornecedor): void {
    this.dialog.open(NovoFornecedorDialogComponent, { width: '760px', maxHeight: '90vh', data: { fornecedor: f } })
      .afterClosed().subscribe((r) => {
        if (r) { this.snack.open(f ? 'Fornecedor atualizado.' : 'Fornecedor cadastrado.', 'OK', { duration: 3000 }); this.carregar(); }
      });
  }

  detalhar(f: Fornecedor): void {
    this.dialog.open(SupplierDetailDialogComponent, { width: '900px', maxHeight: '90vh', data: { id: f.id } })
      .afterClosed().subscribe((r) => {
        if (!r) return;
        if (r.acao === 'editar') this.editar(r.detalhe?.fornecedor ?? f);
        else if (r.acao === 'remover') this.remover(f);
        else this.carregar();
      });
  }

  private remover(f: Fornecedor): void {
    if (!confirm(`Excluir o fornecedor "${f.razaoSocial}" e o histórico de avaliações?`)) return;
    this.api.remover(f.id).subscribe({
      next: () => { this.snack.open('Fornecedor excluído.', 'OK', { duration: 3000 }); this.carregar(); },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  exportar(tipo: 'csv' | 'pdf'): void {
    this.exportando.set(true);
    this.api.relatorio(tipo, this.filtros.getRawValue()).pipe(finalize(() => this.exportando.set(false))).subscribe({
      next: (b) => baixarBlob(b, `fornecedores.${tipo}`),
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  catClasse(c: CategoriaFornecedor): string { return CAT_CLASSE[c] ?? ''; }
  stClasse(s: StatusFornecedor): string { return ST_CLASSE[s] ?? ''; }
  scoreClasse(v: number): string { return v >= 60 ? 'score-high' : v >= 35 ? 'score-medium' : 'score-low'; }
}
