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
import { MatDialogModule, MatDialog } from '@angular/material/dialog';
import { MatSnackBarModule, MatSnackBar } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatDatepickerModule } from '@angular/material/datepicker';

import { CERTIFICADOS_SERVICE } from '../../../services/certificados/certificados-service.token';
import { ReferenciasHttpService } from '../../../services/referencias/referencias-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { apiErrorMessage } from '../../../services/finance/finance-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import {
  CertificadoExportacao, CertificadoFilters, CertificadoMetrics, CertificadoOptions, podeRenovar, venceEm30Dias
} from '../../../../types/certificados-exportacao';
import { CertificadoDetailDialogComponent, CertificadoDetailDialogData } from './certificado-detail-dialog/certificado-detail-dialog.component';
import { CertificadoFormDialogComponent, CertificadoFormDialogData } from './certificado-form-dialog/certificado-form-dialog.component';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import {
  fmtDate, isoDate, saveBlob, scoreColor, statusColor, statusIcon, tipoColor
} from './certificados-utils';

@Component({
  selector: 'app-certificados-exportacao',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatCardModule,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatMenuModule,
    MatDialogModule,
    MatSnackBarModule,
    MatProgressBarModule,
    MatTooltipModule,
    MatDatepickerModule,
    HasPermissionDirective,
  ],
  providers: PT_BR_DATE_PROVIDERS,
  templateUrl: './certificados.component.html',
  styleUrls: ['./certificados.component.scss']
})
export class CertificadosExportacaoComponent implements OnInit, OnDestroy {
  private readonly service = inject(CERTIFICADOS_SERVICE);
  private readonly refs = inject(ReferenciasHttpService);
  private readonly formBuilder = inject(FormBuilder);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);

  certificados: CertificadoExportacao[] = [];
  metrics: CertificadoMetrics | null = null;
  options: CertificadoOptions | null = null;
  paises: RefOption[] = [];

  isLoading = false;
  loadError = '';
  exporting = false;

  filterForm!: FormGroup;

  displayedColumns = [
    'certificateNumber', 'tipo', 'productName', 'destinationCountry',
    'status', 'issueDate', 'expiryDate', 'aiComplianceScore', 'actions'
  ];

  fmtDate = fmtDate;
  statusColor = statusColor;
  statusIcon = statusIcon;
  tipoColor = tipoColor;
  scoreColor = scoreColor;
  podeRenovar = podeRenovar;
  venceEm30Dias = venceEm30Dias;

  private destroy$ = new Subject<void>();

  ngOnInit(): void {
    this.filterForm = this.formBuilder.group({
      q: [''],
      tipo: [''],
      status: [''],
      pais: [''],
      produto: [''],
      orgao: [''],
      validadeInicio: [null as Date | null],
      validadeFim: [null as Date | null],
    });
    this.loadOptions();
    this.loadCertificados();
    this.loadMetrics();
    this.filterForm.valueChanges
      .pipe(debounceTime(300), takeUntil(this.destroy$))
      .subscribe(() => this.loadCertificados());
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
    this.refs.paises().pipe(takeUntil(this.destroy$)).subscribe({
      next: (p) => (this.paises = p.filter((x) => !!x.codigo)),
      error: () => { /* filtro de país fica sem opções; a lista continua funcionando */ }
    });
  }

  private currentFilters(): CertificadoFilters {
    const v = this.filterForm.value;
    return {
      q: v.q, tipo: v.tipo, status: v.status, pais: v.pais, produto: v.produto, orgao: v.orgao,
      validadeInicio: isoDate(v.validadeInicio), validadeFim: isoDate(v.validadeFim)
    };
  }

  loadCertificados(): void {
    this.isLoading = true;
    this.loadError = '';
    this.service.listar(this.currentFilters())
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (list) => { this.certificados = list; this.isLoading = false; },
        error: (err) => {
          this.loadError = apiErrorMessage(err, 'Erro ao carregar certificados');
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

  get hasFilters(): boolean {
    const f = this.currentFilters();
    return Object.values(f).some((x) => !!x);
  }

  clearFilters(): void {
    this.filterForm.reset({ q: '', tipo: '', status: '', pais: '', produto: '', orgao: '' });
  }

  private refresh(): void {
    this.loadCertificados();
    this.loadMetrics();
    this.loadOptions();
  }

  selectCertificado(cert: CertificadoExportacao): void {
    this.dialog.open(CertificadoDetailDialogComponent, {
      width: '1050px',
      maxWidth: '95vw',
      maxHeight: '90vh',
      autoFocus: false,
      panelClass: 'certificado-detail-dialog-panel',
      data: { certificado: cert, options: this.options } as CertificadoDetailDialogData,
    }).afterClosed().pipe(takeUntil(this.destroy$)).subscribe((result) => {
      if (result === 'refresh') this.refresh();
    });
  }

  /** Abre o detalhe e dispara a validação logo em seguida. */
  validar(cert: CertificadoExportacao): void {
    this.service.validar(cert.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (c) => {
        this.showMessage(`Certificado ${c.certificateNumber} validado`, 'success');
        this.refresh();
      },
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao validar o certificado'), 'error')
    });
  }

  renovar(cert: CertificadoExportacao): void {
    this.service.renovar(cert.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (c) => {
        this.showMessage(`Certificado ${c.certificateNumber} criado como renovação`, 'success');
        this.refresh();
      },
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao renovar o certificado'), 'error')
    });
  }

  pdf(cert: CertificadoExportacao): void {
    this.service.pdf(cert.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => saveBlob(d),
      error: (err) => this.showMessage(apiErrorMessage(err, 'Erro ao gerar o PDF'), 'error')
    });
  }

  createCertificado(): void {
    this.dialog.open(CertificadoFormDialogComponent, {
      width: '1000px', maxWidth: '95vw', maxHeight: '92vh', autoFocus: false,
      data: { options: this.options } as CertificadoFormDialogData
    }).afterClosed().pipe(takeUntil(this.destroy$)).subscribe((c: CertificadoExportacao | undefined) => {
      if (c) {
        this.showMessage(`Certificado ${c.certificateNumber} criado com sucesso`, 'success');
        this.refresh();
      }
    });
  }

  exportPDF(): void {
    this.exporting = true;
    this.service.relatorioPdf(this.currentFilters()).pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => { this.exporting = false; saveBlob(d); },
      error: (err) => {
        this.exporting = false;
        this.showMessage(apiErrorMessage(err, 'Erro ao gerar o relatório PDF'), 'error');
      }
    });
  }

  tipoLabel(c: CertificadoExportacao): string {
    return c.tipoLabel ?? this.options?.tipos.find((t) => t.value === c.tipo)?.label ?? c.tipo;
  }

  statusLabel(c: CertificadoExportacao): string {
    return c.statusLabel ?? this.options?.status.find((s) => s.value === c.status)?.label ?? c.status;
  }

  paisNome(iso: string | null): string {
    if (!iso) return '-';
    return this.paises.find((p) => p.codigo === iso)?.nome ?? iso;
  }

  daysToExpiry(date: string | null): number {
    const [y, m, d] = (date ?? '').substring(0, 10).split('-').map(Number);
    const hoje = new Date();
    hoje.setHours(0, 0, 0, 0);
    return Math.round((new Date(y, m - 1, d).getTime() - hoje.getTime()) / 86400000);
  }

  private showMessage(message: string, type: 'success' | 'error' | 'info' = 'info'): void {
    this.snackBar.open(message, 'Fechar', {
      duration: type === 'error' ? 5000 : 3000,
      panelClass: [`snackbar-${type}`]
    });
  }
}
