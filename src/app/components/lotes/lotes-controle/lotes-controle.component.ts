import { Component, OnInit, OnDestroy, inject, ViewChild } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { Subject, takeUntil, debounceTime, forkJoin, of } from 'rxjs';
import { catchError } from 'rxjs/operators';

import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatPaginatorModule, MatPaginator } from '@angular/material/paginator';
import { MatSortModule, MatSort } from '@angular/material/sort';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatChipsModule } from '@angular/material/chips';
import { MatBadgeModule } from '@angular/material/badge';
import { MatMenuModule } from '@angular/material/menu';
import { MatSnackBarModule, MatSnackBar } from '@angular/material/snack-bar';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatDividerModule } from '@angular/material/divider';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatDialogModule, MatDialog } from '@angular/material/dialog';

import { LoteDialogComponent, LoteDialogData } from './lote-dialog/lote-dialog.component';
import {
  LoteAcao,
  LoteAcaoDialogComponent,
  LoteAcaoDialogData,
  LoteAcaoResultado
} from './lote-acao-dialog/lote-acao-dialog.component';
import { LotesHttpService } from '../../../services/lotes/lotes-http.service';
import { ReferenciasHttpService } from '../../../services/referencias/referencias-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { EXPORTACAO_SERVICE } from '../../../services/exportacao/exportacao-service.token';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import {
  Armazem,
  Lote,
  LoteStatus,
  LOTE_STATUS_LABELS,
  KPIMetrics,
  AILotScore
} from '../../../../types/lotes';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';

@Component({
  selector: 'app-lotes-controle',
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
    MatChipsModule,
    MatBadgeModule,
    MatMenuModule,
    MatSnackBarModule,
    MatProgressSpinnerModule,
    MatProgressBarModule,
    MatTooltipModule,
    MatDividerModule,
    MatExpansionModule,
    MatDatepickerModule,
    MatDialogModule,
    HasPermissionDirective
  ],
  providers: [...PT_BR_DATE_PROVIDERS],
  templateUrl: './lotes-controle.component.html',
  styleUrls: ['./lotes-controle.component.scss']
})
export class LotesControleComponent implements OnInit, OnDestroy {
  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  private lotesService = inject(LotesHttpService);
  private referencias = inject(ReferenciasHttpService);
  private exportacoes = inject(EXPORTACAO_SERVICE);
  private formBuilder = inject(FormBuilder);
  private snackBar = inject(MatSnackBar);
  private dialog = inject(MatDialog);

  lots: Lote[] = [];
  filteredLots: Lote[] = [];
  kpiMetrics: KPIMetrics | null = null;
  selectedLot: Lote | null = null;
  /** Painel lateral legado (insights do lote selecionado); os insights também aparecem no diálogo. */
  aiInsights: AILotScore | null = null;

  isLoading = false;
  filterForm!: FormGroup;

  displayedColumns = ['loteNumber', 'productName', 'harvest', 'status', 'warehouseName', 'quantity', 'expiryDate', 'aiScore', 'actions'];

  // Opções reais (referências do backend e dados carregados)
  products: string[] = [];
  productOptions: RefOption[] = [];
  harvests: string[] = [];
  armazens: Armazem[] = [];
  warehouses: { id: string; name: string }[] = [];
  countries: string[] = [];
  paises: RefOption[] = [];
  statuses: LoteStatus[] = ['DISPONIVEL', 'BLOQUEADO', 'QUARENTENA', 'EM_TRANSITO', 'RESERVADO', 'ESGOTADO'];
  readonly statusLabels = LOTE_STATUS_LABELS;

  private destroy$ = new Subject<void>();

  ngOnInit(): void {
    this.filterForm = this.formBuilder.group({
      searchText: [''],
      product: [''],
      harvest: [''],
      status: [''],
      warehouseId: [''],
      destinationCountry: [''],
      expiryDateStart: [null],
      expiryDateEnd: [null],
      aiScoreMin: [null],
      aiScoreMax: [null]
    });
    this.loadReferencias();
    this.loadLots();
    this.filterForm.valueChanges.pipe(debounceTime(250), takeUntil(this.destroy$)).subscribe(() => this.applyFilters());
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  private loadReferencias(): void {
    forkJoin({
      ref: this.lotesService.referencias().pipe(catchError(() => of({ produtos: [], armazens: [], safras: [] }))),
      paises: this.referencias.paises().pipe(catchError(() => of([] as RefOption[])))
    }).subscribe(({ ref, paises }) => {
      this.productOptions = ref.produtos.map((p) => ({ value: p.id, nome: p.nome }));
      this.harvests = ref.safras;
      this.armazens = ref.armazens;
      this.warehouses = ref.armazens.map((a) => ({ id: a.id, name: a.nome }));
      this.paises = paises;
    });
  }

  loadLots(): void {
    this.isLoading = true;
    this.lotesService.getLotes().pipe(takeUntil(this.destroy$)).subscribe({
      next: (lots) => {
        this.lots = lots;
        this.products = [...new Set(lots.map((l) => l.productName).filter(Boolean))].sort();
        this.countries = [...new Set(lots.map((l) => l.destinationCountry).filter((c): c is string => !!c))].sort();
        this.applyFilters();
        this.kpiMetrics = LotesHttpService.kpis(lots);
        this.isLoading = false;
      },
      error: (e: Error) => {
        this.showMessage(e.message, 'error');
        this.isLoading = false;
      }
    });
  }

  applyFilters(): void {
    const f = this.filterForm.value;
    const q = String(f.searchText ?? '').trim().toLowerCase();
    const ini = f.expiryDateStart ? new Date(f.expiryDateStart) : null;
    const fim = f.expiryDateEnd ? new Date(f.expiryDateEnd) : null;
    this.filteredLots = this.lots.filter((l) => {
      const venc = l.expiryDate ? new Date(l.expiryDate + 'T00:00:00') : null;
      return (
        (!q || [l.loteNumber, l.productName, l.warehouseName, l.harvest, l.destinationCountry, l.farmName]
          .some((x) => (x ?? '').toLowerCase().includes(q))) &&
        (!f.product || l.productName === f.product) &&
        (!f.harvest || l.harvest === f.harvest) &&
        (!f.status || l.status === f.status) &&
        (!f.warehouseId || l.warehouseId === f.warehouseId) &&
        (!f.destinationCountry || l.destinationCountry === f.destinationCountry) &&
        (!ini || (venc !== null && venc >= ini)) &&
        (!fim || (venc !== null && venc <= fim)) &&
        (f.aiScoreMin === null || f.aiScoreMin === '' || l.aiScore >= Number(f.aiScoreMin)) &&
        (f.aiScoreMax === null || f.aiScoreMax === '' || l.aiScore <= Number(f.aiScoreMax))
      );
    });
  }

  clearFilters(): void {
    this.filterForm.reset();
    this.applyFilters();
  }

  selectLot(lot: Lote): void {
    this.selectedLot = lot;
    this.openLotDialog('view', lot);
  }

  createLot(): void {
    this.openLotDialog('create', null);
  }

  editLot(lot: Lote): void {
    this.openLotDialog('edit', lot);
  }

  private openLotDialog(mode: 'view' | 'create' | 'edit', lot: Lote | null): void {
    const data: LoteDialogData = {
      lot,
      mode,
      products: this.productOptions,
      harvests: this.harvests,
      warehouses: this.armazens,
      countries: this.paises
    };
    this.dialog
      .open(LoteDialogComponent, {
        width: '90vw',
        maxWidth: '1200px',
        maxHeight: '90vh',
        panelClass: 'lote-dialog-container',
        data
      })
      .afterClosed()
      .subscribe((r?: { action: string }) => {
        if (r?.action === 'created') this.showMessage('Lote criado.', 'success');
        if (r?.action === 'updated') this.showMessage('Lote atualizado.', 'success');
        if (r) {
          this.loadLots();
          this.loadReferencias();
        } else if (mode === 'view') {
          this.loadLots();
        }
      });
  }

  private abrirAcao(acao: LoteAcao, lot: Lote, executar: (r: LoteAcaoResultado) => void): void {
    const abrir = (exportacoes: RefOption[]) => {
      const data: LoteAcaoDialogData = { acao, lote: lot, paises: this.paises, exportacoes };
      this.dialog
        .open(LoteAcaoDialogComponent, { width: '480px', maxWidth: '92vw', data })
        .afterClosed()
        .subscribe((r?: LoteAcaoResultado) => r && executar(r));
    };
    if (acao !== 'exportacao') {
      abrir([]);
      return;
    }
    this.exportacoes.getExportacoes().subscribe({
      next: (l) =>
        abrir(
          l.filter((e) => e.export_status !== 'Cancelled').map((e) => ({
            value: e.export_id,
            nome: e.export_number,
            codigo: e.importer_name || null
          }))
        ),
      error: (e: Error) => this.showMessage(e.message, 'error')
    });
  }

  private executar(obs: ReturnType<LotesHttpService['blockLote']>, ok: string): void {
    this.isLoading = true;
    obs.pipe(takeUntil(this.destroy$)).subscribe({
      next: () => {
        this.showMessage(ok, 'success');
        this.loadLots();
      },
      error: (e: Error) => {
        this.showMessage(e.message, 'error');
        this.isLoading = false;
      }
    });
  }

  blockLot(lot: Lote): void {
    this.abrirAcao('bloquear', lot, (r) =>
      this.executar(this.lotesService.blockLote(lot.id, r.notes ?? '', !!r.quarentena), `Lote ${lot.loteNumber} ${r.quarentena ? 'em quarentena' : 'bloqueado'}.`)
    );
  }

  unblockLot(lot: Lote): void {
    this.abrirAcao('desbloquear', lot, (r) =>
      this.executar(this.lotesService.unblockLote(lot.id, r.notes ?? ''), `Lote ${lot.loteNumber} desbloqueado.`)
    );
  }

  reserveLot(lot: Lote): void {
    this.abrirAcao('reservar', lot, (r) =>
      this.executar(this.lotesService.reserveLote(lot.id, r.quantity ?? 0, r.destination ?? ''), `Reserva registrada no lote ${lot.loteNumber}.`)
    );
  }

  linkExport(lot: Lote): void {
    this.abrirAcao('exportacao', lot, (r) =>
      this.executar(this.lotesService.vincularExportacao(lot.id, r.exportId ?? ''), `Lote ${lot.loteNumber} vinculado à exportação.`)
    );
  }

  formatDate(date: Date | string | null | undefined): string {
    if (!date) return '-';
    const d = typeof date === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(date) ? new Date(date + 'T00:00:00') : new Date(date);
    return d.toLocaleDateString('pt-BR');
  }

  formatQuantity(value: number | undefined | null, unit = 'kg'): string {
    if (value === undefined || value === null) return '-';
    return new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 3 }).format(value) + ' ' + unit;
  }

  nomeStatus(s: LoteStatus): string {
    return LOTE_STATUS_LABELS[s] ?? s;
  }

  getStatusColor(status: LoteStatus): string {
    switch (status) {
      case 'DISPONIVEL': return 'green';
      case 'BLOQUEADO': return 'red';
      case 'QUARENTENA': return 'orange';
      case 'EM_TRANSITO': return 'blue';
      case 'RESERVADO': return 'purple';
      default: return 'grey';
    }
  }

  getStatusIcon(status: LoteStatus): string {
    switch (status) {
      case 'DISPONIVEL': return 'check_circle';
      case 'BLOQUEADO': return 'block';
      case 'QUARENTENA': return 'warning';
      case 'EM_TRANSITO': return 'local_shipping';
      case 'RESERVADO': return 'bookmark';
      case 'ESGOTADO': return 'remove_circle';
      default: return 'help';
    }
  }

  getScoreColor(score: number): string {
    if (score >= 80) return 'green';
    if (score >= 50) return 'yellow';
    return 'red';
  }

  getSeverityColor(severity: string): string {
    switch (severity) {
      case 'CRITICAL': return 'red';
      case 'HIGH': return 'orange';
      case 'MEDIUM': return 'yellow';
      case 'LOW': return 'green';
      default: return 'grey';
    }
  }

  trackByLotId(index: number, lot: Lote): string {
    return lot.id;
  }

  private showMessage(message: string, type: 'success' | 'error' | 'info' = 'info'): void {
    this.snackBar.open(message, 'Fechar', {
      duration: type === 'error' ? 6000 : 3000,
      panelClass: [`snackbar-${type}`]
    });
  }
}
