import { Component, OnInit, OnDestroy, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { Subject, takeUntil, debounceTime } from 'rxjs';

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
import { MatDialogModule, MatDialog } from '@angular/material/dialog';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatNativeDateModule } from '@angular/material/core';

import { RE_SERVICE } from '../../../services/re/re-service.token';
import { REFERENCIAS_SERVICE } from '../../../services/referencias/referencias-service.token';
import { RefOption, refLabel } from '../../../services/referencias/referencias.types';
import { apiErrorMessage } from '../../../services/finance/finance-utils';
import { REFilters, REMetrics, REOptions, REStatus, REStatusOption, RegistroExportacao } from '../../../../types/registro-exportacao';
import { ReDetailDialogComponent, ReDetailDialogData } from './re-detail-dialog/re-detail-dialog.component';
import { ReImportDialogComponent } from './re-import-dialog/re-import-dialog.component';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { isoDate, saveBlob } from '../due/due-utils';
import { reScoreColor, reStatusColor, reStatusIcon } from './re-utils';

@Component({
  selector: 'app-registro-exportacao',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatCardModule, MatButtonModule, MatIconModule, MatTableModule,
    MatFormFieldModule, MatInputModule, MatSelectModule, MatMenuModule, MatSnackBarModule,
    MatProgressBarModule, MatTooltipModule, MatDialogModule, MatDatepickerModule, MatNativeDateModule,
    HasPermissionDirective,
  ],
  templateUrl: './registro-exportacao.component.html',
  styleUrls: ['./registro-exportacao.component.scss']
})
export class RegistroExportacaoComponent implements OnInit, OnDestroy {
  private readonly reService = inject(RE_SERVICE);
  private readonly refs = inject(REFERENCIAS_SERVICE);
  private readonly formBuilder = inject(FormBuilder);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);

  registros: RegistroExportacao[] = [];
  selectedRE: RegistroExportacao | null = null;
  metrics: REMetrics | null = null;
  isLoading = false;
  busyId: string | null = null;
  loadError = '';

  filterForm!: FormGroup;
  labelOf = refLabel;

  displayedColumns = [
    'reNumber', 'exporterName', 'clientName', 'destinationCountry',
    'status', 'migrationScore', 'linkedDueNumber', 'actions'
  ];

  exporters: string[] = [];
  productsList: string[] = [];
  paises: RefOption[] = [];
  statuses: REStatusOption[] = [];

  private readonly destroy$ = new Subject<void>();

  ngOnInit(): void {
    this.filterForm = this.formBuilder.group({
      q: [''], status: [''], exportador: [''], pais: [''], produto: [''],
      inicio: [null as Date | null], fim: [null as Date | null], vinculoDue: [''],
    });
    this.loadFilterOptions();
    this.loadREs();
    this.loadMetrics();
    this.filterForm.valueChanges.pipe(debounceTime(300), takeUntil(this.destroy$)).subscribe(() => this.loadREs());
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  // ---------- Carga ----------

  private loadFilterOptions(): void {
    this.reService.opcoes().pipe(takeUntil(this.destroy$)).subscribe({
      next: (o: REOptions) => {
        this.exporters = o.exportadores ?? [];
        this.productsList = o.produtos ?? [];
        this.statuses = o.status ?? [];
      },
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao carregar opções dos filtros'), 'error')
    });
    this.refs.paises().pipe(takeUntil(this.destroy$)).subscribe({
      next: (p) => (this.paises = p),
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao carregar países'), 'error')
    });
  }

  currentFilters(): REFilters {
    const v = this.filterForm.value;
    return {
      q: v.q, status: v.status, exportador: v.exportador, pais: v.pais, produto: v.produto,
      inicio: isoDate(v.inicio), fim: isoDate(v.fim), vinculoDue: v.vinculoDue
    };
  }

  loadREs(): void {
    this.isLoading = true;
    this.loadError = '';
    this.reService.listar(this.currentFilters()).pipe(takeUntil(this.destroy$)).subscribe({
      next: (registros) => { this.registros = registros ?? []; this.isLoading = false; },
      error: (err) => {
        this.loadError = apiErrorMessage(err, 'Erro ao carregar Registros de Exportação');
        this.isLoading = false;
      }
    });
  }

  loadMetrics(): void {
    this.reService.metricas().pipe(takeUntil(this.destroy$)).subscribe({
      next: (m) => (this.metrics = m),
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao carregar métricas'), 'error')
    });
  }

  private refreshAll(): void {
    this.loadREs();
    this.loadMetrics();
  }

  clearFilters(): void {
    this.filterForm.reset({ q: '', status: '', exportador: '', pais: '', produto: '', inicio: null, fim: null, vinculoDue: '' });
  }

  // ---------- Ações ----------

  selectRE(re: RegistroExportacao): void {
    this.selectedRE = re;
    this.dialog.open(ReDetailDialogComponent, {
      width: '1050px', maxWidth: '95vw', maxHeight: '90vh', autoFocus: false,
      panelClass: 're-detail-dialog-panel',
      data: { re, statuses: this.statuses } as ReDetailDialogData,
    }).afterClosed().pipe(takeUntil(this.destroy$)).subscribe((result) => {
      this.selectedRE = null;
      if (result === 'refresh') this.refreshAll();
    });
  }

  importRE(): void {
    this.dialog.open(ReImportDialogComponent, { maxWidth: '95vw', maxHeight: '92vh', autoFocus: false })
      .afterClosed().pipe(takeUntil(this.destroy$)).subscribe((r) => {
        if (r === 'refresh') this.refreshAll();
      });
  }

  canValidate(re: RegistroExportacao): boolean {
    return re.status !== 'CONVERTIDO' && re.status !== 'ARQUIVADO';
  }

  canConvert(re: RegistroExportacao): boolean {
    return re.status === 'VALIDADO' && !re.linkedDueId;
  }

  canArchive(re: RegistroExportacao): boolean {
    return re.status !== 'ARQUIVADO';
  }

  validar(re: RegistroExportacao): void {
    this.busyId = re.id;
    this.reService.validar(re.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (r) => {
        this.busyId = null;
        this.showMessage(`RE ${r.reNumber}: ${r.statusLabel || r.status}`, r.status === 'DIVERGENTE' ? 'info' : 'success');
        this.refreshAll();
      },
      error: (err) => { this.busyId = null; this.showMessage(apiErrorMessage(err, 'Erro ao validar o RE'), 'error'); }
    });
  }

  converter(re: RegistroExportacao): void {
    this.busyId = re.id;
    this.reService.converter(re.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (res) => {
        this.busyId = null;
        this.refreshAll();
        this.snackBar.open(`DU-E ${res.dueNumber} criada como rascunho`, 'Abrir DU-E', { duration: 10000 })
          .onAction().pipe(takeUntil(this.destroy$))
          .subscribe(() => this.router.navigate(['/home-logged/documentos/due']));
      },
      error: (err) => { this.busyId = null; this.showMessage(apiErrorMessage(err, 'Erro ao converter para DU-E'), 'error'); }
    });
  }

  arquivar(re: RegistroExportacao): void {
    if (!window.confirm(`Arquivar o RE ${re.reNumber}? Um RE arquivado não pode mais ser editado.`)) return;
    this.busyId = re.id;
    this.reService.arquivar(re.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: () => { this.busyId = null; this.showMessage('RE arquivado', 'success'); this.refreshAll(); },
      error: (err) => { this.busyId = null; this.showMessage(apiErrorMessage(err, 'Erro ao arquivar o RE'), 'error'); }
    });
  }

  pdf(re: RegistroExportacao): void {
    this.reService.pdf(re.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => saveBlob(d.blob, d.filename),
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao baixar o PDF'), 'error')
    });
  }

  exportPDF(): void {
    this.reService.relatorioPdf(this.currentFilters()).pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => saveBlob(d.blob, d.filename),
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao gerar o relatório PDF'), 'error')
    });
  }

  // ---------- Apresentação ----------

  getStatusColor(status: REStatus): string { return reStatusColor(status); }
  getStatusIcon(status: REStatus): string { return reStatusIcon(status); }
  getScoreColor(score: number | null | undefined): string { return reScoreColor(score); }

  private showMessage(message: string, type: 'success' | 'error' | 'info' = 'info'): void {
    this.snackBar.open(message, 'Fechar', {
      duration: type === 'error' ? 5000 : 3000,
      panelClass: [`snackbar-${type}`]
    });
  }
}


