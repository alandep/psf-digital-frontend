import { Component, OnInit, OnDestroy, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { Subject, takeUntil, debounceTime } from 'rxjs';

import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatMenuModule } from '@angular/material/menu';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatSnackBarModule, MatSnackBar } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatDialogModule, MatDialog } from '@angular/material/dialog';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatNativeDateModule } from '@angular/material/core';

import { DUE_SERVICE } from '../../../services/due/due-service.token';
import { apiErrorMessage } from '../../../services/finance/finance-utils';
import { DUE, DueFilters, DueMetrics, DueOptions, DueStatus, DueStatusOption } from '../../../../types/due';
import { DueDetailDialogComponent, DueDetailDialogData } from './due-detail-dialog/due-detail-dialog.component';
import { NovaDueDialogComponent, NovaDueResult } from './nova-due-dialog/nova-due-dialog.component';
import { dueScoreColor, dueStatusColor, dueStatusIcon, isoDate, saveBlob } from './due-utils';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';

@Component({
  selector: 'app-due',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule,
    MatCardModule, MatButtonModule, MatIconModule, MatTableModule, MatFormFieldModule,
    MatInputModule, MatSelectModule, MatMenuModule, MatCheckboxModule, MatSnackBarModule,
    MatProgressBarModule, MatTooltipModule, MatDialogModule, MatDatepickerModule, MatNativeDateModule,
    HasPermissionDirective,
  ],
  templateUrl: './due.component.html',
  styleUrls: ['./due.component.scss']
})
export class DueComponent implements OnInit, OnDestroy {
  private readonly dueService = inject(DUE_SERVICE);
  private readonly formBuilder = inject(FormBuilder);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);

  dues: DUE[] = [];
  /** DU-E marcada na grade (usada por "Exportar XML"). */
  selectedDue: DUE | null = null;
  metrics: DueMetrics | null = null;

  isLoading = false;
  loadError = '';
  hasFilters = false;

  filterForm!: FormGroup;

  displayedColumns = [
    'select', 'dueNumber', 'exporterName', 'importerName', 'destinationCountry',
    'productName', 'status', 'completionPercentage', 'aiComplianceScore', 'actions'
  ];

  exporters: string[] = [];
  countries: string[] = [];
  ports: string[] = [];
  statuses: DueStatusOption[] = [];
  productsList: string[] = [];

  private destroy$ = new Subject<void>();

  ngOnInit(): void {
    this.filterForm = this.formBuilder.group({
      q: [''], status: [''], exportador: [''], pais: [''], produto: [''], porto: [''],
      inicio: [null], fim: [null],
    });
    this.loadFilterOptions();
    this.loadDues();
    this.loadMetrics();
    this.filterForm.valueChanges
      .pipe(debounceTime(300), takeUntil(this.destroy$))
      .subscribe(() => this.loadDues());
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  private currentFilters(): DueFilters {
    const v = this.filterForm.value;
    return {
      q: v.q, status: v.status, exportador: v.exportador, pais: v.pais, produto: v.produto,
      porto: v.porto, inicio: isoDate(v.inicio), fim: isoDate(v.fim),
    };
  }

  private loadFilterOptions(): void {
    this.dueService.opcoes().pipe(takeUntil(this.destroy$)).subscribe({
      next: (o: DueOptions) => {
        this.exporters = o.exportadores ?? [];
        this.countries = o.paises ?? [];
        this.ports = o.portos ?? [];
        this.productsList = o.produtos ?? [];
        this.statuses = o.status ?? [];
      },
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao carregar opções de filtro'), 'error')
    });
  }

  loadDues(): void {
    this.isLoading = true;
    this.loadError = '';
    const filters = this.currentFilters();
    this.hasFilters = Object.values(filters).some(v => v !== null && v !== undefined && String(v).trim() !== '');
    this.dueService.listar(filters).pipe(takeUntil(this.destroy$)).subscribe({
      next: (dues) => {
        this.dues = dues;
        if (this.selectedDue && !dues.some(d => d.id === this.selectedDue!.id)) this.selectedDue = null;
        this.isLoading = false;
      },
      error: (err) => {
        this.loadError = apiErrorMessage(err, 'Erro ao carregar DU-Es');
        this.dues = [];
        this.isLoading = false;
      }
    });
  }

  loadMetrics(): void {
    this.dueService.metricas().pipe(takeUntil(this.destroy$)).subscribe({
      next: (m) => { this.metrics = m; },
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao carregar métricas'), 'error')
    });
  }

  clearFilters(): void {
    this.filterForm.reset({ q: '', status: '', exportador: '', pais: '', produto: '', porto: '', inicio: null, fim: null });
  }

  // ---- Ações ----

  openDetail(due: DUE, edit = false): void {
    const ref = this.dialog.open(DueDetailDialogComponent, {
      width: '1100px', maxWidth: '95vw', maxHeight: '90vh', autoFocus: false,
      panelClass: 'due-detail-dialog-panel',
      data: { due, statuses: this.statuses, edit } as DueDetailDialogData,
    });
    ref.afterClosed().pipe(takeUntil(this.destroy$)).subscribe((result) => {
      if (result === 'refresh') {
        this.loadDues();
        this.loadMetrics();
        this.loadFilterOptions();
      }
    });
  }

  toggleSelect(due: DUE): void {
    this.selectedDue = this.selectedDue?.id === due.id ? null : due;
  }

  createDue(): void {
    this.dialog.open(NovaDueDialogComponent, { width: '520px', maxWidth: '95vw' })
      .afterClosed().pipe(takeUntil(this.destroy$))
      .subscribe((res: NovaDueResult | undefined) => {
        if (!res) return;
        const req$ = res.exportId ? this.dueService.criarDaExportacao(res.exportId) : this.dueService.criar({});
        req$.pipe(takeUntil(this.destroy$)).subscribe({
          next: (due) => {
            this.showMessage(`DU-E ${due.dueNumber} criada como rascunho`, 'success');
            this.loadDues();
            this.loadMetrics();
            this.loadFilterOptions();
            this.openDetail(due, true);
          },
          error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao criar DU-E'), 'error')
        });
      });
  }

  exportPDF(): void {
    this.dueService.relatorioPdf(this.currentFilters()).pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => saveBlob(d.blob, d.filename),
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao exportar relatório PDF'), 'error')
    });
  }

  exportXML(due: DUE | null = this.selectedDue): void {
    if (!due) return;
    this.dueService.xml(due.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => saveBlob(d.blob, d.filename),
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao exportar XML'), 'error')
    });
  }

  // ---- Apresentação ----

  getStatusColor(status: DueStatus): string { return dueStatusColor(status); }
  getStatusIcon(status: DueStatus): string { return dueStatusIcon(status); }
  getScoreColor(score: number): string { return dueScoreColor(score); }

  private showMessage(message: string, type: 'success' | 'error' | 'info' = 'info'): void {
    this.snackBar.open(message, 'Fechar', {
      duration: type === 'error' ? 5000 : 3000,
      panelClass: [`snackbar-${type}`]
    });
  }
}
