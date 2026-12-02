import { Component, OnInit, OnDestroy, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { Observable, Subject, takeUntil, debounceTime } from 'rxjs';

import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBarModule, MatSnackBar } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatDialogModule, MatDialog } from '@angular/material/dialog';

import { INVOICES_SERVICE } from '../../../services/invoices/invoices-service.token';
import { apiErrorMessage } from '../../../services/finance/finance-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import {
  Invoice, InvoiceDownload, InvoiceFilters, InvoiceMetrics, InvoiceOptions
} from '../../../../types/invoice';
import { InvoiceDetailDialogComponent, InvoiceDetailDialogData } from './invoice-detail-dialog/invoice-detail-dialog.component';
import { InvoiceFormDialogComponent, InvoiceFormDialogData } from './invoice-form-dialog/invoice-form-dialog.component';
import { InvoiceNewDialogComponent } from './invoice-new-dialog/invoice-new-dialog.component';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import {
  fmtMoney, isoDate, podeEditar, saveBlob, scoreColor, statusColor, statusIcon
} from './invoice-utils';

@Component({
  selector: 'app-invoice',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatCardModule, MatButtonModule, MatIconModule, MatTableModule,
    MatFormFieldModule, MatInputModule, MatSelectModule, MatMenuModule, MatSnackBarModule, MatProgressBarModule,
    MatTooltipModule, MatDatepickerModule, MatDialogModule, HasPermissionDirective,
  ],
  providers: PT_BR_DATE_PROVIDERS,
  templateUrl: './invoice.component.html',
  styleUrls: ['./invoice.component.scss']
})
export class InvoiceComponent implements OnInit, OnDestroy {
  private readonly service = inject(INVOICES_SERVICE);
  private readonly formBuilder = inject(FormBuilder);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);

  invoices: Invoice[] = [];
  selectedInvoice: Invoice | null = null;
  metrics: InvoiceMetrics | null = null;
  options: InvoiceOptions | null = null;

  isLoading = false;
  loadError = '';
  exporting = false;

  filterForm!: FormGroup;

  displayedColumns = [
    'invoiceNumber', 'buyerName', 'buyerCountry', 'totalValue',
    'currency', 'status', 'completionPercentage', 'aiDocScore', 'actions'
  ];

  statusColor = statusColor;
  statusIcon = statusIcon;
  scoreColor = scoreColor;
  fmtMoney = fmtMoney;
  podeEditar = podeEditar;

  private destroy$ = new Subject<void>();

  ngOnInit(): void {
    this.filterForm = this.formBuilder.group({
      q: [''], status: [''], comprador: [''], pais: [''], moeda: [''], porto: [''],
      inicio: [null as Date | null], fim: [null as Date | null],
    });
    this.loadOptions();
    this.loadInvoices();
    this.loadMetrics();
    this.filterForm.valueChanges
      .pipe(debounceTime(300), takeUntil(this.destroy$))
      .subscribe(() => this.loadInvoices());
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  private loadOptions(): void {
    this.service.opcoes().pipe(takeUntil(this.destroy$)).subscribe({
      next: (o) => (this.options = o),
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao carregar as opções dos filtros'), 'error')
    });
  }

  private currentFilters(): InvoiceFilters {
    const v = this.filterForm.value;
    return {
      q: v.q, status: v.status, comprador: v.comprador, pais: v.pais, moeda: v.moeda, porto: v.porto,
      inicio: isoDate(v.inicio), fim: isoDate(v.fim)
    };
  }

  get hasFilters(): boolean {
    return Object.values(this.currentFilters()).some((x) => !!x);
  }

  loadInvoices(): void {
    this.isLoading = true;
    this.loadError = '';
    this.service.listar(this.currentFilters()).pipe(takeUntil(this.destroy$)).subscribe({
      next: (list) => { this.invoices = list; this.isLoading = false; },
      error: (err) => {
        this.loadError = apiErrorMessage(err, 'Erro ao carregar invoices');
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
    this.filterForm.reset({ q: '', status: '', comprador: '', pais: '', moeda: '', porto: '' });
  }

  private refresh(): void {
    this.loadInvoices();
    this.loadMetrics();
    this.loadOptions();
  }

  selectInvoice(inv: Invoice): void {
    this.selectedInvoice = inv;
    this.dialog.open(InvoiceDetailDialogComponent, {
      width: '1100px', maxWidth: '95vw', maxHeight: '90vh', autoFocus: false,
      panelClass: 'invoice-detail-dialog-panel',
      data: { invoice: inv, options: this.options } as InvoiceDetailDialogData,
    }).afterClosed().pipe(takeUntil(this.destroy$)).subscribe((result) => {
      this.selectedInvoice = null;
      if (result === 'refresh') this.refresh();
    });
  }

  createInvoice(): void {
    this.dialog.open(InvoiceNewDialogComponent, { autoFocus: false })
      .afterClosed().pipe(takeUntil(this.destroy$)).subscribe((inv: Invoice | undefined) => {
        if (!inv) return;
        this.showMessage(`Invoice ${inv.invoiceNumber} criada`, 'success');
        this.refresh();
        this.editInvoice(inv);
      });
  }

  editInvoice(inv: Invoice): void {
    this.dialog.open(InvoiceFormDialogComponent, {
      width: '1100px', maxWidth: '95vw', maxHeight: '92vh', autoFocus: false,
      data: { invoice: inv, options: this.options } as InvoiceFormDialogData
    }).afterClosed().pipe(takeUntil(this.destroy$)).subscribe((r: Invoice | undefined) => {
      if (r) {
        this.showMessage(`Invoice ${r.invoiceNumber} salva`, 'success');
        this.refresh();
      }
    });
  }

  aprovar(inv: Invoice): void {
    this.service.mudarStatus(inv.id, { status: 'APROVADA' }).pipe(takeUntil(this.destroy$)).subscribe({
      next: (r) => { this.showMessage(`Invoice ${r.invoiceNumber} aprovada`, 'success'); this.refresh(); },
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao aprovar a invoice'), 'error')
    });
  }

  duplicar(inv: Invoice): void {
    this.service.duplicar(inv.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (r) => { this.showMessage(`Invoice ${r.invoiceNumber} criada como cópia`, 'success'); this.refresh(); },
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao duplicar a invoice'), 'error')
    });
  }

  pdf(inv: Invoice): void { this.baixar(this.service.pdf(inv.id), 'Erro ao gerar o PDF'); }
  docx(inv: Invoice): void { this.baixar(this.service.docx(inv.id), 'Erro ao gerar o DOCX'); }

  exportPDF(): void { this.exportar(this.service.relatorioPdf(this.currentFilters()), 'Erro ao gerar o relatório PDF'); }
  exportDOCX(): void { this.exportar(this.service.relatorioDocx(this.currentFilters()), 'Erro ao gerar o relatório DOCX'); }

  private baixar(obs: Observable<InvoiceDownload>, msg: string): void {
    obs.pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => saveBlob(d),
      error: (err) => this.showMessage(apiErrorMessage(err, msg), 'error')
    });
  }

  private exportar(obs: Observable<InvoiceDownload>, msg: string): void {
    this.exporting = true;
    obs.pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => { this.exporting = false; saveBlob(d); },
      error: (err) => { this.exporting = false; this.showMessage(apiErrorMessage(err, msg), 'error'); }
    });
  }

  statusLabel(inv: Invoice): string {
    return inv.statusLabel ?? this.options?.status.find((s) => s.value === inv.status)?.label ?? inv.status;
  }

  private showMessage(message: string, type: 'success' | 'error' | 'info' = 'info'): void {
    this.snackBar.open(message, 'Fechar', {
      duration: type === 'error' ? 5000 : 3000,
      panelClass: [`snackbar-${type}`]
    });
  }
}
