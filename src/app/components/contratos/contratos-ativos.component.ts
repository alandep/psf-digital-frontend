import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatNativeDateModule } from '@angular/material/core';
import { MatChipsModule } from '@angular/material/chips';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatDialogModule, MatDialog } from '@angular/material/dialog';
import { MatSnackBarModule, MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatBadgeModule } from '@angular/material/badge';
import { MatMenuModule } from '@angular/material/menu';
import { MatDividerModule } from '@angular/material/divider';
import { ContratosHttpService } from '../../services/contratos/contratos-http.service';
import { saveBlob } from '../../shared/utils/file-download';
import { ContractEditDialogComponent } from './contract-edit-dialog/contract-edit-dialog.component';
import { PT_BR_DATE_PROVIDERS } from '../../shared/date/pt-br-date-adapter';
import { toIsoDate } from '../../shared/date/date-utils';
import {
  ConfirmarAcaoDialogComponent,
  ConfirmDialogData
} from '../admin/usuarios/confirmar-acao-dialog/confirmar-acao-dialog.component';
import { 
  Contract, 
  ContractFilters, 
} from '../../../types/contracts';

/** Opções dos Filtros Avançados (status/moedas/incoterms/exportadores do backend; países dos contratos reais). */
interface OpcoesFiltro {
  statuses: { value: string; label: string }[];
  currencies: string[];
  incoterms: { value: string; label: string }[];
  countries: { code: string; name: string }[];
  exporters: { id: string; name: string }[];
}
import { HasPermissionDirective } from '../../directives/has-permission.directive';

@Component({
  selector: 'app-contratos-ativos',
  standalone: true,
  imports: [
    HasPermissionDirective,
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
    MatDatepickerModule,
    MatChipsModule,
    MatProgressSpinnerModule,
    MatDialogModule,
    MatSnackBarModule,
    MatTooltipModule,
    MatExpansionModule,
    MatBadgeModule,
    MatMenuModule,
    MatDividerModule
  ],
  providers: [...PT_BR_DATE_PROVIDERS],
  templateUrl: './contratos-ativos.component.html',
  styleUrls: ['./contratos-ativos.component.scss']
})
export class ContratosAtivosComponent implements OnInit {
  private readonly contractsService = inject(ContratosHttpService);
  private readonly fb = inject(FormBuilder);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly router = inject(Router);

  public contracts: Contract[] = [];
  public filterOptions: OpcoesFiltro | null = null;
  public isLoading = false;
  
  // KPIs específicos para contratos ativos
  public activeContracts = 0;
  public totalActiveValue = 0;
  public upcomingShipments = 0;
  public uniqueCountries = 0;

  // Filtros específicos baseados em contratos ativos
  public activeCurrencies: string[] = [];
  public activeIncoterms: { value: string; label: string }[] = [];
  public activeCountries: { code: string; name: string }[] = [];

  public filtroForm: FormGroup;

  constructor() {
    this.filtroForm = this.fb.group({
      currency: [[]],
      incoterm: [[]],
      countries: [[]],
      exporter_id: [[]],
      value_min: [null],
      value_max: [null],
      date_from: [null],
      date_to: [null]
    });
  }

  ngOnInit(): void {
    this.loadData();
  }

  private loadData(): void {
    this.isLoading = true;
    
    // Carregar opções de filtro
    this.contractsService.getFilterOptions().subscribe({
      next: (o) => {
        this.filterOptions = {
          statuses: o.statuses,
          currencies: o.currencies,
          incoterms: o.incoterms,
          exporters: o.exporters,
          countries: this.filterOptions?.countries ?? []
        };
        this.atualizarPaises();
      },
      error: () => {
        // Falha silenciosa ao carregar opções de filtro
      }
    });

    // Carregar apenas contratos ativos
    this.loadActiveContracts();
  }

  private loadActiveContracts(additionalFilters?: Partial<ContractFilters>): void {
    this.isLoading = true;
    
    // Sempre filtrar por status "Active"
    const filters: ContractFilters = {
      status: ['Active'],
      ...additionalFilters
    };
    
    this.contractsService.getContracts(filters).subscribe({
      next: (contracts) => {
        this.contracts = contracts;
        this.calculateKPIs();
        this.updateFilterOptions();
        this.isLoading = false;
      },
      error: () => {
        this.isLoading = false;
        this.snackBar.open('Erro ao carregar contratos ativos', 'Fechar', { duration: 3000 });
      }
    });
  }

  private calculateKPIs(): void {
    this.activeContracts = this.contracts.length;
    this.totalActiveValue = this.contracts.reduce((sum, c) => sum + c.total_value, 0);
    
    // Embarques nos próximos 30 dias
    const thirtyDaysFromNow = new Date();
    thirtyDaysFromNow.setDate(thirtyDaysFromNow.getDate() + 30);
    
    const hoje = new Date();
    hoje.setHours(0, 0, 0, 0);
    this.upcomingShipments = this.contracts.filter((c) => {
      if (!c.shipment_date) return false;
      const d = new Date(String(c.shipment_date).slice(0, 10) + 'T00:00:00');
      return d >= hoje && d <= thirtyDaysFromNow;
    }).length;

    this.uniqueCountries = new Set(this.contracts.map(c => c.country_destination)).size;
  }

  private updateFilterOptions(): void {
    // Atualizar opções de filtro baseadas nos contratos ativos
    this.activeCurrencies = [...new Set(this.contracts.map(c => c.currency))];
    
    this.activeIncoterms = [...new Set(this.contracts.map((c) => c.incoterm))].sort().map((v) => ({ value: v, label: v }));
    this.activeCountries = [...new Set(this.contracts.map((c) => c.country_destination).filter(Boolean))]
      .sort()
      .map((n) => ({ code: n, name: n }));
    this.atualizarPaises();
  }

  public applyFilters(): void {
    const formValue = this.filtroForm.value;
    
    const additionalFilters: Partial<ContractFilters> = {
      currency: formValue.currency?.length ? formValue.currency : undefined,
      incoterm: formValue.incoterm?.length ? formValue.incoterm : undefined,
      countries: formValue.countries?.length ? formValue.countries : undefined,
      exporter_id: formValue.exporter_id?.length ? formValue.exporter_id : undefined,
      value_min: formValue.value_min || undefined,
      value_max: formValue.value_max || undefined,
      date_from: toIsoDate(formValue.date_from) ?? undefined,
      date_to: toIsoDate(formValue.date_to) ?? undefined
    };

    this.loadActiveContracts(additionalFilters);
  }

  public clearFilters(): void {
    this.filtroForm.reset({
      currency: [],
      incoterm: [],
      countries: [],
      exporter_id: [],
      value_min: null,
      value_max: null,
      date_from: null,
      date_to: null
    });
    
    this.loadActiveContracts();
  }

  public editContract(contract: Contract): void {
    const dialogRef = this.dialog.open(ContractEditDialogComponent, {
      width: '900px',
      maxWidth: '95vw',
      maxHeight: '90vh',
      panelClass: 'contract-dialog-panel',
      data: {
        contract: { ...contract },
        filterOptions: this.filterOptions,
        isEditMode: true
      }
    });

    dialogRef.afterClosed().subscribe(result => {
      if (result) {
        this.snackBar.open('Contrato atualizado com sucesso!', 'Fechar', {
          duration: 3000,
          panelClass: ['success-snackbar']
        });
        // Recarregar a lista
        this.loadActiveContracts();
      }
    });
  }

  public goToNewContracts(): void {
    this.router.navigate(['/home-logged/contratos/novo']);
  }

  public viewContractDetails(contract: Contract): void {
    // Abre o diálogo de contrato (centralizado) para visualização/edição
    this.editContract(contract);
  }

  public trackShipment(contract: Contract): void {
    this.router.navigate(['/home-logged/logistica/embarque']);
  }

  /** Encerra o contrato (ACTIVE → CLOSED) ou cancela; transições validadas no backend. */
  public closeContract(contract: Contract, status: 'Closed' | 'Cancelled' = 'Closed'): void {
    const data: ConfirmDialogData = {
      title: status === 'Closed' ? 'Encerrar contrato' : 'Cancelar contrato',
      message: `Confirmar ${status === 'Closed' ? 'o encerramento' : 'o cancelamento'} do contrato ${contract.contract_number}?`,
      icon: status === 'Closed' ? 'task_alt' : 'cancel',
      iconColor: status === 'Closed' ? '#1976d2' : '#f44336',
      confirmText: status === 'Closed' ? 'Encerrar' : 'Cancelar contrato',
      confirmColor: status === 'Closed' ? 'primary' : 'warn'
    };
    this.dialog
      .open(ConfirmarAcaoDialogComponent, { width: '440px', data })
      .afterClosed()
      .subscribe((ok: boolean) => {
        if (!ok) return;
        this.contractsService.updateContract(contract.contract_id!, { ...contract, status }).subscribe({
          next: () => {
            this.snackBar.open(status === 'Closed' ? 'Contrato encerrado.' : 'Contrato cancelado.', 'Fechar', { duration: 3000 });
            this.loadActiveContracts();
          },
          error: (e: Error & { errors?: { message: string }[] }) =>
            this.snackBar.open(e.errors?.map((x) => x.message).join(' · ') || e.message, 'Fechar', { duration: 6000 })
        });
      });
  }

  /** PDF do contrato gerado no backend a partir do template e das variáveis do contrato. */
  public baixarPdf(contract: Contract): void {
    this.contractsService.baixarPdf(contract.contract_id!).subscribe({
      next: (blob) => saveBlob(blob, `contrato-${contract.contract_number}.pdf`),
      error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
    });
  }

  /** Países presentes nos contratos carregados (para o filtro de destino). */
  private atualizarPaises(): void {
    if (!this.filterOptions) return;
    const nomes = [...new Set(this.contracts.map((c) => c.country_destination).filter(Boolean))].sort();
    this.filterOptions.countries = nomes.map((n) => ({ code: n, name: n }));
  }

  public formatCurrency(value: number, currency: string): string {
    return new Intl.NumberFormat('pt-BR', {
      style: 'currency',
      currency: /^[A-Z]{3}$/.test(currency || '') ? currency : 'USD',
      minimumFractionDigits: 2
    }).format(value || 0);
  }

  public formatDate(date: string | Date | null | undefined): string {
    if (!date) return 'N/A';
    return new Date(date).toLocaleDateString('pt-BR');
  }

  private diasAteEmbarque(date: string | Date | null | undefined): number | null {
    if (!date) return null;
    const d = new Date(String(date).slice(0, 10) + 'T00:00:00');
    const hoje = new Date();
    hoje.setHours(0, 0, 0, 0);
    return Math.round((d.getTime() - hoje.getTime()) / 86_400_000);
  }

  public getDaysUntilShipment(date: string | Date | null | undefined): number | string {
    return this.diasAteEmbarque(date) ?? '-';
  }

  public isShipmentSoon(date: string | Date | null | undefined): boolean {
    const d = this.diasAteEmbarque(date);
    return d !== null && d >= 0 && d <= 30;
  }

  public getDaysColor(date: string | Date | null | undefined): string {
    const d = this.diasAteEmbarque(date);
    if (d === null) return '#666';
    if (d < 0) return '#f44336';
    if (d <= 15) return '#ff9800';
    return '#4caf50';
  }

  public getIncotermLabel(incoterm: string): string {
    return incoterm;
  }

  public getCurrencyLabel(currency: string): string {
    return currency;
  }
}
