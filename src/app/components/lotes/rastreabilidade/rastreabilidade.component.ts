import { Component, OnInit, OnDestroy, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { Subject, takeUntil, debounceTime, forkJoin, of } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';

// Angular Material Components
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatChipsModule } from '@angular/material/chips';
import { MatBadgeModule } from '@angular/material/badge';
import { MatTabsModule } from '@angular/material/tabs';
import { MatListModule } from '@angular/material/list';
import { MatSnackBarModule, MatSnackBar } from '@angular/material/snack-bar';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatDividerModule } from '@angular/material/divider';
import { MatExpansionModule } from '@angular/material/expansion';

// Services and Types
import { RastreabilidadeHttpService } from '../../../services/lotes/rastreabilidade-http.service';
import { saveBlob } from '../../../shared/utils/file-download';
import { RastreabilidadeDetailDialogComponent } from './rastreabilidade-detail-dialog/rastreabilidade-detail-dialog.component';
import {
  RastreabilidadeLote,
  RastreabilidadeMetrics
} from '../../../../types/rastreabilidade';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';

@Component({
  selector: 'app-rastreabilidade',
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
    MatTabsModule,
    MatListModule,
    MatSnackBarModule,
    MatProgressSpinnerModule,
    MatProgressBarModule,
    MatTooltipModule,
    MatDividerModule,
    MatExpansionModule,
    MatDialogModule,
    HasPermissionDirective
  ],
  templateUrl: './rastreabilidade.component.html',
  styleUrls: ['./rastreabilidade.component.scss']
})
export class RastreabilidadeComponent implements OnInit, OnDestroy {

  // Services
  private rastreabilidadeService = inject(RastreabilidadeHttpService);
  private formBuilder = inject(FormBuilder);
  private snackBar = inject(MatSnackBar);
  private dialog = inject(MatDialog);

  // Data State
  lotes: RastreabilidadeLote[] = [];
  filteredLotes: RastreabilidadeLote[] = [];
  metrics: RastreabilidadeMetrics | null = null;

  // UI State
  isLoading = false;

  // Forms
  filterForm!: FormGroup;
  aiSearchText = '';
  /** Interpretação da última pergunta (IA ou busca local) e origem. */
  interpretacaoIa: string | null = null;
  origemIa: string | null = null;
  exportando = false;

  // Table Configuration
  displayedColumns = [
    'loteNumber',
    'productName',
    'harvest',
    'farmName',
    'currentStatus',
    'currentLocation',
    'destinationCountry',
    'clientName',
    'actions'
  ];

  // Filter Options
  harvests: string[] = [];
  farms: string[] = [];
  warehouses: string[] = [];
  countries: string[] = [];
  clients: string[] = [];
  containers: string[] = [];
  statuses: string[] = [];

  private destroy$ = new Subject<void>();

  ngOnInit(): void {
    this.initializeForms();
    this.loadLotes();
    this.loadMetrics();
    this.setupFilterSubscription();
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  // ================================
  // INITIALIZATION
  // ================================

  private initializeForms(): void {
    this.filterForm = this.formBuilder.group({
      searchText: [''],
      harvest: [''],
      farm: [''],
      warehouse: [''],
      container: [''],
      vessel: [''],
      destinationCountry: [''],
      client: [''],
      status: ['']
    });
  }

  /** Opções de filtro derivadas dos lotes reais carregados. */
  private loadFilterOptions(): void {
    const uniq = (f: (l: RastreabilidadeLote) => string | null | undefined) =>
      [...new Set(this.lotes.map(f).filter((x): x is string => !!x))].sort((a, b) => a.localeCompare(b, 'pt-BR'));
    this.harvests = uniq((l) => l.harvest);
    this.farms = uniq((l) => l.farmName);
    this.warehouses = uniq((l) => l.currentLocation);
    this.countries = uniq((l) => l.destinationCountry);
    this.clients = uniq((l) => l.clientName);
    this.containers = uniq((l) => l.containerNumber);
    this.statuses = uniq((l) => l.currentStatus);
  }

  private setupFilterSubscription(): void {
    this.filterForm.valueChanges
      .pipe(debounceTime(250), takeUntil(this.destroy$))
      .subscribe(() => {
        this.applyFilters();
      });
  }

  // ================================
  // DATA LOADING
  // ================================

  loadLotes(): void {
    this.isLoading = true;
    this.rastreabilidadeService.getLotes()
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (lotes) => {
          this.lotes = lotes;
          this.loadFilterOptions();
          this.applyFilters();
          this.isLoading = false;
        },
        error: (e: Error) => {
          this.showMessage(e.message, 'error');
          this.isLoading = false;
        }
      });
  }

  loadMetrics(): void {
    this.rastreabilidadeService.getMetrics()
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (metrics) => {
          this.metrics = metrics;
        },
        error: () => {
        }
      });
  }

  applyFilters(base: RastreabilidadeLote[] = this.lotes): void {
    const f = this.filterForm.value;
    const q = String(f.searchText ?? '').trim().toLowerCase();
    this.filteredLotes = base.filter(
      (l) =>
        (!q || [l.loteNumber, l.productName, l.farmName, l.clientName, l.containerNumber, l.vesselName, l.dueNumber, l.blNumber, l.invoiceNumber]
          .some((x) => (x ?? '').toLowerCase().includes(q))) &&
        (!f.harvest || l.harvest === f.harvest) &&
        (!f.farm || l.farmName === f.farm) &&
        (!f.warehouse || l.currentLocation === f.warehouse) &&
        (!f.container || (l.containerNumber ?? '').toLowerCase().includes(String(f.container).toLowerCase())) &&
        (!f.vessel || (l.vesselName ?? '').toLowerCase().includes(String(f.vessel).toLowerCase())) &&
        (!f.destinationCountry || l.destinationCountry === f.destinationCountry) &&
        (!f.client || l.clientName === f.client) &&
        (!f.status || l.currentStatus === f.status)
    );
  }

  clearFilters(): void {
    this.filterForm.reset();
    this.aiSearchText = '';
    this.interpretacaoIa = null;
    this.origemIa = null;
    this.applyFilters();
  }

  // ================================
  // AI SEARCH
  // ================================

  searchNaturalLanguage(): void {
    if (!this.aiSearchText.trim()) {
      this.interpretacaoIa = null;
      this.origemIa = null;
      this.applyFilters();
      return;
    }

    this.isLoading = true;
    this.rastreabilidadeService.searchByNaturalLanguage(this.aiSearchText)
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (r) => {
          this.applyFilters(r.lotes ?? []);
          this.interpretacaoIa = r.interpretacao;
          this.origemIa = r.origem;
          this.isLoading = false;
          this.showMessage(`${this.filteredLotes.length} lote(s) encontrado(s)`, 'info');
        },
        error: (e: Error) => {
          this.showMessage(e.message, 'error');
          this.isLoading = false;
        }
      });
  }

  onAISearchInput(event: Event): void {
    this.aiSearchText = (event.target as HTMLInputElement).value;
  }

  onAISearchKeydown(event: KeyboardEvent): void {
    if (event.key === 'Enter') {
      this.searchNaturalLanguage();
    }
  }

  applySearchChip(text: string): void {
    this.aiSearchText = text;
    this.searchNaturalLanguage();
  }

  // ================================
  // LOT SELECTION
  // ================================

  selectLote(lote: RastreabilidadeLote): void {
    this.isLoading = true;
    forkJoin({
      timeline: this.rastreabilidadeService.getTimeline(lote.id),
      documents: this.rastreabilidadeService.getDocuments(lote.id).pipe(catchError(() => of([]))),
      aiInsights: this.rastreabilidadeService.getAIInsights(lote.id).pipe(catchError(() => of(null))),
      supplyChainNodes: this.rastreabilidadeService.getSupplyChainNodes(lote.id).pipe(catchError(() => of([])))
    })
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: ({ timeline, documents, aiInsights, supplyChainNodes }) => {
          this.isLoading = false;
          this.dialog
            .open(RastreabilidadeDetailDialogComponent, {
            width: '1100px',
            maxWidth: '96vw',
            maxHeight: '92vh',
            autoFocus: false,
            panelClass: 'rastreabilidade-detail-panel',
            data: { lote, timeline, documents, aiInsights, supplyChainNodes }
          })
            .afterClosed()
            .subscribe((mudou?: boolean) => {
              if (mudou) {
                this.loadLotes();
                this.loadMetrics();
              }
            });
        },
        error: (e: Error) => {
          this.isLoading = false;
          this.showMessage(e.message, 'error');
        }
      });
  }

  // ================================
  // EXPORT METHODS
  // ================================

  exportPDF(): void {
    this.exportar('pdf');
  }

  exportExcel(): void {
    this.exportar('xlsx');
  }

  /** Relatório real gerado no backend com o mesmo filtro de texto/pergunta da tela. */
  private exportar(tipo: 'pdf' | 'xlsx'): void {
    const q = (this.aiSearchText || this.filterForm.value.searchText || '').trim() || undefined;
    this.exportando = true;
    this.rastreabilidadeService.relatorio(tipo, q).subscribe({
      next: (blob) => {
        this.exportando = false;
        saveBlob(blob, `rastreabilidade-${new Date().toISOString().slice(0, 10)}.${tipo}`);
      },
      error: (e: Error) => {
        this.exportando = false;
        this.showMessage(e.message, 'error');
      }
    });
  }

  // ================================
  // UTILITY METHODS
  // ================================

  formatDate(date: Date | string | undefined): string {
    if (!date) return '-';
    return new Date(date).toLocaleDateString('pt-BR');
  }

  getStatusColor(status: string): string {
    switch (status) {
      case 'Entregue': return 'green';
      case 'Em Trânsito': return 'blue';
      case 'No Porto': return 'purple';
      case 'No Armazém': return 'orange';
      case 'Bloqueado':
      case 'Quarentena': return 'red';
      default: return 'grey';
    }
  }

  trackByLoteId(index: number, lote: RastreabilidadeLote): string {
    return lote.id;
  }

  private showMessage(message: string, type: 'success' | 'error' | 'info' = 'info'): void {
    this.snackBar.open(message, 'Fechar', {
      duration: type === 'error' ? 5000 : 3000,
      panelClass: [`snackbar-${type}`]
    });
  }
}
