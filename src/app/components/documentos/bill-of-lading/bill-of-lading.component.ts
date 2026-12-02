import { Component, OnInit, OnDestroy, inject, ViewChild, AfterViewInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { Observable, Subject, takeUntil, debounceTime } from 'rxjs';

import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule, MatTableDataSource } from '@angular/material/table';
import { MatPaginatorModule, MatPaginator } from '@angular/material/paginator';
import { MatSortModule, MatSort } from '@angular/material/sort';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatDialogModule, MatDialog } from '@angular/material/dialog';
import { MatProgressBarModule } from '@angular/material/progress-bar';

import { BILLS_OF_LADING_SERVICE } from '../../../services/bills-of-lading/bills-of-lading-service.token';
import { apiErrorMessage } from '../../../services/finance/finance-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import {
  BillOfLading, BLDownload, BLFilters, BLMetrics, BLOption, BLOptions, BLStatus
} from '../../../../types/bill-of-lading';
import { BlDetailDialogComponent, BlDetailDialogData } from './bl-detail-dialog/bl-detail-dialog.component';
import { BlFormDialogComponent, BlFormDialogData } from './bl-form-dialog/bl-form-dialog.component';
import { BlNewDialogComponent } from './bl-new-dialog/bl-new-dialog.component';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { STATUS_FALLBACK_LABEL, fmtDate, isoDate, podeEditar, saveBlob } from './bl-utils';
@Component({
  selector: 'app-bill-of-lading',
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
    MatTooltipModule,
    MatSnackBarModule,
    MatDatepickerModule,
    MatDialogModule,
    MatProgressBarModule,
    HasPermissionDirective
  ],
  providers: PT_BR_DATE_PROVIDERS,
  templateUrl: './bill-of-lading.component.html',
  styleUrls: ['./bill-of-lading.component.scss']
})
export class BillOfLadingComponent implements OnInit, OnDestroy, AfterViewInit {

  private readonly service = inject(BILLS_OF_LADING_SERVICE);
  private readonly fb = inject(FormBuilder);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  private readonly destroy$ = new Subject<void>();

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  dataSource = new MatTableDataSource<BillOfLading>([]);
  metrics: BLMetrics | null = null;
  options: BLOptions | null = null;
  selectedBL: BillOfLading | null = null;
  filterForm!: FormGroup;
  isLoading = false;
  loadError = '';
  exporting = false;

  displayedColumns: string[] = [
    'blNumber', 'type', 'shipper', 'consignee', 'vessel', 'voyage',
    'portLoading', 'portDischarge', 'containers', 'status', 'issueDate', 'actions'
  ];

  fmtDate = fmtDate;

  get types(): BLOption[] { return this.options?.tipos ?? []; }
  get statuses(): BLOption[] { return this.options?.status ?? []; }

  ngOnInit(): void {
    this.filterForm = this.fb.group({
      searchText: [''],
      type: [''],
      status: [''],
      dateStart: [null as Date | null],
      dateEnd: [null as Date | null]
    });
    this.loadOptions();
    this.loadData();
    this.loadMetrics();
    this.filterForm.valueChanges
      .pipe(debounceTime(300), takeUntil(this.destroy$))
      .subscribe(() => this.loadData());
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  private currentFilters(): BLFilters {
    const v = this.filterForm.value;
    return {
      q: v.searchText, tipo: v.type, status: v.status,
      inicio: isoDate(v.dateStart) ?? undefined, fim: isoDate(v.dateEnd) ?? undefined
    };
  }

  get hasFilters(): boolean {
    return Object.values(this.currentFilters()).some((x) => !!x);
  }

  clearFilters(): void {
    this.filterForm.reset({ searchText: '', type: '', status: '', dateStart: null, dateEnd: null });
  }

  private loadOptions(): void {
    this.service.opcoes().pipe(takeUntil(this.destroy$)).subscribe({
      next: (o) => (this.options = o),
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao carregar as opções dos filtros'))
    });
  }

  loadData(): void {
    this.isLoading = true;
    this.loadError = '';
    this.service.listar(this.currentFilters()).pipe(takeUntil(this.destroy$)).subscribe({
      next: (data) => { this.dataSource.data = data; this.isLoading = false; },
      error: (err) => {
        this.dataSource.data = [];
        this.loadError = apiErrorMessage(err, 'Erro ao carregar Bills of Lading');
        this.isLoading = false;
      }
    });
  }

  private loadMetrics(): void {
    this.service.metricas().pipe(takeUntil(this.destroy$)).subscribe({
      next: (m) => (this.metrics = m),
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao carregar métricas'))
    });
  }

  private refresh(): void {
    this.loadData();
    this.loadMetrics();
  }

  getStatusLabel(bl: BillOfLading): string {
    return bl.statusLabel ?? this.statuses.find((s) => s.value === bl.status)?.label
      ?? STATUS_FALLBACK_LABEL[bl.status as BLStatus] ?? bl.status;
  }

  canEdit(bl: BillOfLading): boolean { return podeEditar(bl.status); }

  viewDetails(bl: BillOfLading): void {
    this.selectedBL = bl;
    this.dialog.open(BlDetailDialogComponent, {
      width: '1100px', maxWidth: '95vw', maxHeight: '90vh', autoFocus: false,
      panelClass: 'bl-detail-dialog-panel',
      data: { bl, options: this.options } as BlDetailDialogData
    }).afterClosed().pipe(takeUntil(this.destroy$)).subscribe((result) => {
      this.selectedBL = null;
      if (result === 'refresh') this.refresh();
    });
  }

  editBL(bl: BillOfLading): void {
    this.abrirFormulario(bl);
  }

  private abrirFormulario(bl: BillOfLading): void {
    this.dialog.open(BlFormDialogComponent, {
      width: '1000px', maxWidth: '95vw', maxHeight: '92vh', autoFocus: false,
      panelClass: 'bl-form-dialog-panel',
      data: { bl, options: this.options } as BlFormDialogData
    }).afterClosed().pipe(takeUntil(this.destroy$)).subscribe((r: BillOfLading | undefined) => {
      if (r) {
        this.showMessage(`BL ${r.blNumber} salvo`);
        this.refresh();
      }
    });
  }

  openNewBLDialog(): void {
    this.dialog.open(BlNewDialogComponent, { autoFocus: false })
      .afterClosed().pipe(takeUntil(this.destroy$)).subscribe((bl: BillOfLading | undefined) => {
        if (!bl) return;
        this.showMessage(`BL ${bl.blNumber} criado`);
        this.refresh();
        this.abrirFormulario(bl);
      });
  }

  exportCSV(): void { this.exportar(this.service.relatorioCsv(this.currentFilters()), 'Erro ao gerar o relatório CSV'); }
  exportPDF(): void { this.exportar(this.service.relatorioPdf(this.currentFilters()), 'Erro ao gerar o relatório PDF'); }

  private exportar(obs: Observable<BLDownload>, msg: string): void {
    this.exporting = true;
    obs.pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => { this.exporting = false; saveBlob(d); },
      error: (err) => { this.exporting = false; this.showMessage(apiErrorMessage(err, msg)); }
    });
  }

  private showMessage(message: string): void {
    this.snackBar.open(message, 'Fechar', { duration: 4000 });
  }
}