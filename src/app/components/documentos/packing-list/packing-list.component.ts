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
import { MatChipsModule } from '@angular/material/chips';
import { MatSnackBarModule, MatSnackBar } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatDividerModule } from '@angular/material/divider';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatDialogModule, MatDialog } from '@angular/material/dialog';
import { PACKING_LISTS_SERVICE } from '../../../services/packing-lists/packing-lists-service.token';
import { apiErrorMessage } from '../../../services/finance/finance-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import {
  PackingList, PackingListDownload, PackingListFilters, PackingListMetrics, PackingListOption, PackingListOptions,
  PackingListStatus
} from '../../../../types/packing-list';
import {
  PackingListDetailDialogComponent, PackingListDetailDialogData
} from './packing-list-detail-dialog/packing-list-detail-dialog.component';
import { PackingListNewDialogComponent } from './packing-list-new-dialog/packing-list-new-dialog.component';
import { PackingListFormDialogComponent, PackingListFormDialogData } from './packing-list-form-dialog/packing-list-form-dialog.component';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { STATUS_FALLBACK_LABEL, fmtWeight, isoDate, saveBlob, statusClass } from './packing-list-utils';

@Component({
  selector: 'app-packing-list',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatCardModule, MatButtonModule, MatIconModule, MatTableModule,
    MatPaginatorModule, MatSortModule, MatFormFieldModule, MatInputModule, MatSelectModule, MatChipsModule,
    MatSnackBarModule, MatProgressBarModule, MatTooltipModule, MatDividerModule, MatDatepickerModule,
    MatDialogModule, HasPermissionDirective
  ],
  providers: PT_BR_DATE_PROVIDERS,
  templateUrl: './packing-list.component.html',
  styleUrls: ['./packing-list.component.scss']
})
export class PackingListComponent implements OnInit, OnDestroy, AfterViewInit {
  private readonly service = inject(PACKING_LISTS_SERVICE);
  private readonly fb = inject(FormBuilder);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  private readonly destroy$ = new Subject<void>();

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  dataSource = new MatTableDataSource<PackingList>([]);
  selectedItem: PackingList | null = null;
  metrics: PackingListMetrics | null = null;
  options: PackingListOptions | null = null;
  isLoading = false;
  loadError = '';
  exporting = false;
  filterForm!: FormGroup;

  displayedColumns: string[] = [
    'packingListNumber', 'linkedInvoice', 'exporter', 'buyer', 'totalPackages',
    'totalGrossWeight', 'totalNetWeight', 'status', 'actions'
  ];

  get statuses(): PackingListOption[] { return this.options?.status ?? []; }
  get buyers(): PackingListOption[] {
    return (this.options?.compradores ?? []).map((c) => typeof c === 'string' ? { value: c, label: c } : c);
  }

  ngOnInit(): void {
    this.filterForm = this.fb.group({
      q: [''], status: [''], comprador: [''],
      inicio: [null as Date | null], fim: [null as Date | null]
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

  private currentFilters(): PackingListFilters {
    const v = this.filterForm.value;
    return {
      q: v.q, status: v.status, comprador: v.comprador,
      inicio: isoDate(v.inicio) ?? undefined, fim: isoDate(v.fim) ?? undefined
    };
  }

  get hasFilters(): boolean {
    return Object.values(this.currentFilters()).some((x) => !!x);
  }

  private loadOptions(): void {
    this.service.opcoes().pipe(takeUntil(this.destroy$)).subscribe({
      next: (o) => (this.options = o),
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao carregar as opções dos filtros'), 'error')
    });
  }

  loadData(): void {
    this.isLoading = true;
    this.loadError = '';
    this.service.listar(this.currentFilters()).pipe(takeUntil(this.destroy$)).subscribe({
      next: (data) => { this.dataSource.data = data; this.isLoading = false; },
      error: (err) => {
        this.dataSource.data = [];
        this.loadError = apiErrorMessage(err, 'Erro ao carregar packing lists');
        this.isLoading = false;
      }
    });
  }

  loadMetrics(): void {
    this.service.metricas().pipe(takeUntil(this.destroy$)).subscribe({
      next: (m) => (this.metrics = m),
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao carregar métricas'), 'error')
    });
  }

  clearFilters(): void {
    this.filterForm.reset({ q: '', status: '', comprador: '', inicio: null, fim: null });
  }

  private refresh(): void {
    this.loadData();
    this.loadMetrics();
    this.loadOptions();
  }

  selectItem(item: PackingList): void {
    this.selectedItem = item;
    this.dialog.open(PackingListDetailDialogComponent, {
      width: '1100px', maxWidth: '95vw', maxHeight: '90vh', autoFocus: false,
      panelClass: 'packing-list-detail-dialog-panel',
      data: { item, options: this.options } as PackingListDetailDialogData
    }).afterClosed().pipe(takeUntil(this.destroy$)).subscribe((result) => {
      this.selectedItem = null;
      if (result === 'refresh') this.refresh();
    });
  }

  createPackingList(): void {
    this.dialog.open(PackingListNewDialogComponent, { autoFocus: false })
      .afterClosed().pipe(takeUntil(this.destroy$)).subscribe((pl: PackingList | undefined) => {
        if (!pl) return;
        this.showMessage(`Packing list ${pl.packingListNumber} criada`, 'success');
        this.refresh();
        this.dialog.open(PackingListFormDialogComponent, {
          width: '1100px', maxWidth: '95vw', maxHeight: '92vh', autoFocus: false,
          data: { item: pl, options: this.options } as PackingListFormDialogData
        }).afterClosed().pipe(takeUntil(this.destroy$)).subscribe((r: PackingList | undefined) => {
          if (r) {
            this.showMessage(`Packing list ${r.packingListNumber} salva`, 'success');
            this.refresh();
          }
        });
      });
  }

  exportCSV(): void { this.exportar(this.service.relatorioCsv(this.currentFilters()), 'Erro ao gerar o relatório CSV'); }
  exportPDF(): void { this.exportar(this.service.relatorioPdf(this.currentFilters()), 'Erro ao gerar o relatório PDF'); }

  private exportar(obs: Observable<PackingListDownload>, msg: string): void {
    this.exporting = true;
    obs.pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => { this.exporting = false; saveBlob(d); },
      error: (err) => { this.exporting = false; this.showMessage(apiErrorMessage(err, msg), 'error'); }
    });
  }

  getStatusLabel(item: PackingList): string {
    return item.statusLabel ?? this.statuses.find((s) => s.value === item.status)?.label
      ?? STATUS_FALLBACK_LABEL[item.status as PackingListStatus] ?? item.status;
  }

  getStatusColor(status: PackingListStatus): string { return statusClass(status); }
  formatWeight(value: number): string { return fmtWeight(value); }

  private showMessage(message: string, type: 'success' | 'error' | 'info' = 'info'): void {
    this.snackBar.open(message, 'Fechar', {
      duration: type === 'error' ? 5000 : 3000,
      panelClass: [`snackbar-${type}`]
    });
  }
}
