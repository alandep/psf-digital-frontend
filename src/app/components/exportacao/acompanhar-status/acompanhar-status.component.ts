import { Component, OnInit, ViewChild, OnDestroy, Inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule, ReactiveFormsModule, FormBuilder, FormGroup } from '@angular/forms';
import { Router } from '@angular/router';
import { Subject, takeUntil, interval } from 'rxjs';

// Angular Material imports
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule, MatTableDataSource } from '@angular/material/table';
import { MatPaginatorModule, MatPaginator } from '@angular/material/paginator';
import { MatSortModule, MatSort } from '@angular/material/sort';
import { MatChipsModule } from '@angular/material/chips';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatMenuModule } from '@angular/material/menu';
import { MatDividerModule } from '@angular/material/divider';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatBadgeModule } from '@angular/material/badge';
import { MatSidenavModule } from '@angular/material/sidenav';
import { MatListModule } from '@angular/material/list';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatDialogModule, MatDialog } from '@angular/material/dialog';
import { MatSnackBarModule, MatSnackBar } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatStepperModule } from '@angular/material/stepper';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatNativeDateModule } from '@angular/material/core';

import { EXPORTACAO_SERVICE } from '../../../services/exportacao/exportacao-service.token';
import { IExportacaoService, PainelExportacoes } from '../../../services/exportacao/exportacao-service.interface';
import { ExportService } from '../../../../services/exportService';
import { 
  Exportacao, 
  ExportacaoFilterOptions, 
  ExportacaoDashboard, 
  RiskAlert,
  AIAssistantMessage,
  SiscomexIntegration,
  AISuggestion
} from '../../../../types/exportacao';
import { StatusDetalheDialogComponent, StatusDetalheDialogData } from './status-detalhe-dialog/status-detalhe-dialog.component';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';

interface StatusTrackingData {
  exportacao: Exportacao;
  timeline: TimelineEvent[];
  alerts: StatusAlert[];
}

interface TimelineEvent {
  id: string;
  date: Date;
  title: string;
  description: string;
  status: 'completed' | 'current' | 'pending' | 'delayed' | 'blocked';
  icon: string;
  details?: string;
  documents?: string[];
  estimatedCompletion?: Date;
}

interface StatusAlert {
  id: string;
  type: 'critical' | 'warning' | 'info' | 'success';
  title: string;
  message: string;
  timestamp: Date;
  actionRequired: boolean;
  suggestedAction?: string;
  exportId: string;
}



@Component({
  selector: 'app-acompanhar-status',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    ReactiveFormsModule,
    MatCardModule,
    MatButtonModule,
    MatIconModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    MatPaginatorModule,
    MatSortModule,
    MatChipsModule,
    MatProgressSpinnerModule,
    MatTooltipModule,
    MatMenuModule,
    MatDividerModule,
    MatButtonToggleModule,
    MatProgressBarModule,
    MatBadgeModule,
    MatSidenavModule,
    MatListModule,
    MatExpansionModule,
    MatSlideToggleModule,
    MatDialogModule,
    MatSnackBarModule,
    MatTabsModule,
    MatCheckboxModule,
    MatStepperModule,
    MatDatepickerModule,
    MatNativeDateModule,
    HasPermissionDirective
  ],
  templateUrl: './acompanhar-status.component.html',
  styleUrls: ['./acompanhar-status.component.scss']
})
export class AcompanharStatusComponent implements OnInit, OnDestroy {
  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  private destroy$ = new Subject<void>();
  
  // Dados principais
  exportacoes: Exportacao[] = [];
  trackingData: StatusTrackingData[] = [];
  dashboardData!: PainelExportacoes;
  alerts: StatusAlert[] = [];
  
  // Controles de filtro
  filterForm!: FormGroup;
  selectedView: 'cards' | 'timeline' | 'table' = 'cards';
  statusFilter: string[] = [];
  priorityFilter: string[] = [];
  
  // Estados da UI
  loading = false;
  realTimeUpdates = true;
  selectedExport: Exportacao | null = null;
  
  // Configurações de atualização
  refreshInterval = 30000; // 30 segundos
  
  // Matríz de dados para tabela
  dataSource = new MatTableDataSource<Exportacao>();
  displayedColumns: string[] = [
    'select',
    'export_number', 
    'product_name', 
    'importer_name',
    'status',
    'progress',
    'eta_delivery',
    'alerts',
    'actions'
  ];

  // Opções de filtro
  statusOptions = [
    { value: 'Draft', label: 'Rascunho', color: 'grey' },
    { value: 'Processing', label: 'Processando', color: 'blue' },
    { value: 'Approved', label: 'Aprovado', color: 'green' },
    { value: 'Shipped', label: 'Embarcado', color: 'indigo' },
    { value: 'Completed', label: 'Concluído', color: 'success' },
    { value: 'Blocked', label: 'Bloqueado', color: 'warn' },
    { value: 'Cancelled', label: 'Cancelado', color: 'red' }
  ];

  priorityOptions = [
    { value: 'Low', label: 'Baixa', color: 'grey' },
    { value: 'Medium', label: 'Média', color: 'orange' },
    { value: 'High', label: 'Alta', color: 'red' },
    { value: 'Critical', label: 'Crítica', color: 'warn' }
  ];

  constructor(
    @Inject(EXPORTACAO_SERVICE) private exportacaoService: IExportacaoService,
    private fb: FormBuilder,
    private router: Router,
    private snackBar: MatSnackBar,
    private exportService: ExportService,
    private dialog: MatDialog
  ) {
    this.initializeFilterForm();
  }

  ngOnInit(): void {
    this.loadData();
    this.setupRealTimeUpdates();
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  private initializeFilterForm(): void {
    this.filterForm = this.fb.group({
      searchText: [''],
      status: [[]],
      priority: [[]],
      dateFrom: [null],
      dateTo: [null],
      importer: [''],
      product: [''],
      alertsOnly: [false],
      delayedOnly: [false]
    });

    // Reação aos filtros em tempo real
    this.filterForm.valueChanges
      .pipe(takeUntil(this.destroy$))
      .subscribe(() => {
        this.applyFilters();
      });
  }

  private loadData(): void {
    this.loading = true;

    // Carrega exportações
    this.exportacaoService.getExportacoes()
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (exportacoes) => {
          this.exportacoes = exportacoes;
          this.dataSource.data = exportacoes;
          this.buildTrackingData();
          this.setupTableConfiguration();
          this.loading = false;
        },
        error: (error) => {
          this.showMessage('Erro ao carregar dados', 'error');
          this.loading = false;
        }
      });

    // Carrega dashboard
    this.exportacaoService.getDashboardData()
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (dashboard) => {
          this.dashboardData = dashboard;
        },
        error: (error) => {
        }
      });

  }

  private setupTableConfiguration(): void {
    if (this.paginator) {
      this.dataSource.paginator = this.paginator;
    }
    if (this.sort) {
      this.dataSource.sort = this.sort;
    }
  }

  private setupRealTimeUpdates(): void {
    if (this.realTimeUpdates) {
      interval(this.refreshInterval)
        .pipe(takeUntil(this.destroy$))
        .subscribe(() => {
          this.refreshData();
        });
    }
  }

  /** Linha do tempo e alertas derivados apenas dos dados reais da exportação (datas e status). */
  private buildTrackingData(): void {
    this.trackingData = this.exportacoes.map(exp => ({
      exportacao: exp,
      timeline: this.buildTimeline(exp),
      alerts: this.buildAlerts(exp)
    }));
    this.loadAlerts();
  }

  private buildTimeline(exp: Exportacao): TimelineEvent[] {
    const st = exp.export_status;
    const ordem = ['Draft', 'Processing', 'Approved', 'Shipped', 'Completed'];
    const idx = ordem.indexOf(st);
    const situacao = (etapa: number): TimelineEvent['status'] => {
      if (st === 'Blocked') return etapa <= 1 ? 'blocked' : 'pending';
      if (st === 'Cancelled') return 'pending';
      if (idx > etapa) return 'completed';
      return idx === etapa ? 'current' : 'pending';
    };
    const data = (v?: Date | string): Date | undefined => (v ? new Date(v) : undefined);
    const criado = new Date(exp.created_at);
    const atualizado = data(exp.updated_at) ?? criado;
    const eventos: TimelineEvent[] = [
      { id: 'criado', date: criado, title: 'Exportação criada', description: 'Cadastro inicial no EIP', status: 'completed', icon: 'add_circle' },
      { id: 'processamento', date: atualizado, title: 'Em processamento', description: 'Documentação e registro da exportação', status: situacao(1), icon: 'description' },
      { id: 'aprovado', date: atualizado, title: 'Aprovada', description: 'Liberada para embarque', status: situacao(2), icon: 'verified_user' }
    ];
    const etd = data(exp.etd);
    eventos.push({
      id: 'embarque', date: etd ?? atualizado, title: 'Embarque',
      description: etd ? `ETD ${etd.toLocaleDateString('pt-BR')} · ${exp.port_origin ?? ''}` : 'ETD não informado',
      status: situacao(3), icon: 'local_shipping', estimatedCompletion: etd
    });
    const eta = data(exp.eta);
    const atrasada = !!eta && eta.getTime() < Date.now() && st !== 'Completed' && st !== 'Cancelled';
    eventos.push({
      id: 'entrega', date: eta ?? atualizado, title: 'Entrega no destino',
      description: eta ? `ETA ${eta.toLocaleDateString('pt-BR')} · ${exp.port_destination ?? ''}` : 'ETA não informado',
      status: atrasada ? 'delayed' : situacao(4), icon: 'flag', estimatedCompletion: eta
    });
    return eventos;
  }

  private buildAlerts(exp: Exportacao): StatusAlert[] {
    const alerts: StatusAlert[] = [];
    const quando = new Date(exp.updated_at ?? exp.created_at);
    if (exp.export_status === 'Blocked') {
      alerts.push({ id: `bloq_${exp.export_id}`, type: 'critical', title: 'Exportação bloqueada', message: 'A exportação está bloqueada e precisa de ação.', timestamp: quando, actionRequired: true, suggestedAction: 'Abrir os detalhes e resolver as pendências', exportId: exp.export_id });
    }
    const fim = ['Completed', 'Cancelled'].includes(exp.export_status);
    if (exp.eta && !fim) {
      const dias = Math.ceil((new Date(exp.eta).getTime() - Date.now()) / 86400000);
      if (dias < 0) {
        alerts.push({ id: `atraso_${exp.export_id}`, type: 'critical', title: 'ETA vencido', message: `ETA ultrapassado há ${-dias} dia(s).`, timestamp: quando, actionRequired: true, suggestedAction: 'Atualizar o ETA ou concluir a exportação', exportId: exp.export_id });
      } else if (dias <= 3 && exp.export_status !== 'Shipped') {
        alerts.push({ id: `prazo_${exp.export_id}`, type: 'warning', title: 'Prazo de entrega apertado', message: `Faltam ${dias} dia(s) para o ETA e a carga não embarcou.`, timestamp: quando, actionRequired: true, suggestedAction: 'Priorizar o embarque', exportId: exp.export_id });
      }
    }
    if (exp.etd && ['Draft', 'Processing', 'Approved'].includes(exp.export_status) && new Date(exp.etd).getTime() < Date.now()) {
      alerts.push({ id: `etd_${exp.export_id}`, type: 'warning', title: 'ETD vencido sem embarque', message: 'A data prevista de embarque já passou.', timestamp: quando, actionRequired: true, suggestedAction: 'Confirmar o embarque ou reprogramar o ETD', exportId: exp.export_id });
    }
    return alerts;
  }

  private loadAlerts(): void {
    this.alerts = this.trackingData.flatMap(data => data.alerts);
  }

  private applyFilters(): void {
    const filters = this.filterForm.value;
    let filteredData = [...this.exportacoes];

    // Filtro de texto
    if (filters.searchText) {
      const searchLower = filters.searchText.toLowerCase();
      filteredData = filteredData.filter(exp => 
        exp.export_number.toLowerCase().includes(searchLower) ||
        exp.product_name.toLowerCase().includes(searchLower) ||
        exp.importer_name.toLowerCase().includes(searchLower)
      );
    }

    // Filtro de status
    if (filters.status?.length > 0) {
      filteredData = filteredData.filter(exp => 
        filters.status.includes(exp.export_status)
      );
    }

    // Filtro apenas com alertas
    if (filters.alertsOnly) {
      const exportsWithAlerts = this.alerts.map(alert => alert.exportId);
      filteredData = filteredData.filter(exp => 
        exportsWithAlerts.includes(exp.export_id)
      );
    }

    // Filtro apenas atrasados
    if (filters.delayedOnly) {
      filteredData = filteredData.filter(exp => {
        if (!exp.eta) return false;
        const today = new Date();
        const delivery = new Date(exp.eta);
        return delivery < today && !['Completed'].includes(exp.export_status);
      });
    }

    this.dataSource.data = filteredData;
  }

  private refreshData(): void {
    this.exportacaoService.getExportacoes()
      .pipe(takeUntil(this.destroy$))
      .subscribe(exportacoes => {
        if (JSON.stringify(exportacoes) !== JSON.stringify(this.exportacoes)) {
          this.exportacoes = exportacoes;
          this.dataSource.data = exportacoes;
          this.buildTrackingData();
          
          this.showMessage('Dados atualizados', 'success');
        }
      });
  }

  // Métodos de UI
  changeView(view: 'cards' | 'timeline' | 'table'): void {
    this.selectedView = view;
  }

  toggleRealTimeUpdates(): void {
    this.realTimeUpdates = !this.realTimeUpdates;
    if (this.realTimeUpdates) {
      this.setupRealTimeUpdates();
      this.showMessage('Atualizações em tempo real ativadas', 'success');
    } else {
      this.showMessage('Atualizações em tempo real desativadas', 'info');
    }
  }

  selectExport(exportacao: Exportacao): void {
    this.selectedExport = exportacao;

    const tracking = this.trackingData.find(t => t.exportacao.export_id === exportacao.export_id);

    const data: StatusDetalheDialogData = {
      exportacao,
      timeline: tracking?.timeline ?? [],
      alerts: this.getAlertsForExport(exportacao.export_id),
      statusColor: this.getStatusColor(exportacao.export_status),
      statusLabel: this.getStatusLabel(exportacao.export_status),
      progress: this.getProgressPercentage(exportacao.export_status),
      onResolveAlert: (alert) => this.resolveAlert(alert)
    };

    this.dialog.open(StatusDetalheDialogComponent, {
      width: '640px',
      maxWidth: '92vw',
      autoFocus: true,
      panelClass: 'status-detalhe-dialog-panel',
      data
    });
  }

  getStatusColor(status: string): string {
    const statusOption = this.statusOptions.find(opt => opt.value === status);
    return statusOption?.color || 'grey';
  }

  getStatusLabel(status: string): string {
    const statusOption = this.statusOptions.find(opt => opt.value === status);
    return statusOption?.label || status;
  }

  getProgressPercentage(status: string): number {
    const progressMap: { [key: string]: number } = {
      'Draft': 10,
      'Processing': 40,
      'Approved': 60,
      'Shipped': 85,
      'Completed': 100,
      'Cancelled': 0,
      'Blocked': 0
    };
    return progressMap[status] || 0;
  }

  getTimelineIcon(event: TimelineEvent): string {
    return event.icon;
  }

  getTimelineStatus(event: TimelineEvent): string {
    switch (event.status) {
      case 'completed': return 'completed';
      case 'current': return 'current'; 
      case 'pending': return 'pending';
      case 'delayed': return 'delayed';
      case 'blocked': return 'blocked';
      default: return 'pending';
    }
  }

  getAlertIcon(type: string): string {
    switch (type) {
      case 'critical': return 'error';
      case 'warning': return 'warning'; 
      case 'info': return 'info';
      case 'success': return 'check_circle';
      default: return 'info';
    }
  }

  getAlertColor(type: string): string {
    switch (type) {
      case 'critical': return 'warn';
      case 'warning': return 'accent';
      case 'info': return 'primary';
      case 'success': return 'primary'; 
      default: return 'primary';
    }
  }

  // Actions
  viewDetails(exportacao: Exportacao): void {
    this.router.navigate(['/home-logged/exportacao/detalhes', exportacao.export_id]);
  }

  exportToExcel(): void {
    const columns = [
      { key: 'export_number', label: 'Nº Exportação' },
      { key: 'product_name', label: 'Produto' },
      { key: 'importer_name', label: 'Importador' },
      { key: 'destination_country', label: 'País Destino' },
      { key: 'quantity', label: 'Quantidade' },
      { key: 'total_value', label: 'Valor Total' },
      { key: 'currency', label: 'Moeda' },
      { key: 'incoterm', label: 'Incoterm' },
      { key: 'port_origin', label: 'Porto Origem' },
      { key: 'export_status', label: 'Status' },
      { key: 'eta', label: 'ETA Entrega' }
    ];
    this.exportService.exportToCSV(this.dataSource.filteredData, columns, 'acompanhar-status-exportacoes');
    this.showMessage('Arquivo exportado com sucesso!', 'success');
  }

  refreshManual(): void {
    this.loading = true; 
    this.refreshData();
    setTimeout(() => {
      this.loading = false;
    }, 1000);
  }

  clearFilters(): void {
    this.filterForm.reset({
      searchText: '',
      status: [],
      priority: [],
      dateFrom: null,
      dateTo: null,
      importer: '', 
      product: '',
      alertsOnly: false,
      delayedOnly: false
    });
  }

  resolveAlert(alert: StatusAlert): void {
    this.alerts = this.alerts.filter(a => a.id !== alert.id);
    this.showMessage('Alerta resolvido com sucesso', 'success');
  }

  editExport(exportacao: Exportacao): void {
    this.router.navigate(['/home-logged/exportacao/editar', exportacao.export_id]);
  }

  exportRowToPDF(exportacao: Exportacao): void {
    const columns = [
      { key: 'export_number', label: 'Nº Exportação' },
      { key: 'product_name', label: 'Produto' },
      { key: 'importer_name', label: 'Importador' },
      { key: 'destination_country', label: 'País Destino' },
      { key: 'quantity', label: 'Quantidade' },
      { key: 'total_value', label: 'Valor Total' },
      { key: 'currency', label: 'Moeda' },
      { key: 'incoterm', label: 'Incoterm' },
      { key: 'port_origin', label: 'Porto Origem' },
      { key: 'export_status', label: 'Status' },
      { key: 'eta', label: 'ETA Entrega' }
    ];
    this.exportService.exportToPDF(
      `Exportação ${exportacao.export_number}`,
      [exportacao],
      columns,
      `exportacao-${exportacao.export_number}`
    );
    this.showMessage('PDF gerado com sucesso!', 'success');
  }

  openAlertExport(alert: StatusAlert): void {
    const found = this.exportacoes.find(exp => exp.export_id === alert.exportId);
    if (found) {
      this.selectExport(found);
    }
  }

  private showMessage(message: string, type: 'success' | 'error' | 'info' | 'warning' = 'info'): void {
    this.snackBar.open(message, 'Fechar', {
      duration: 3000,
      panelClass: [`snack-${type}`],
      horizontalPosition: 'right',
      verticalPosition: 'top'
    });
  }

  // Método para otimização de performance na lista
  trackByExportId(index: number, item: Exportacao): string {
    return item.export_id;
  }

  // Métodos auxiliares para filtros de alertas
  getAlertsForExport(exportId: string): StatusAlert[] {
    return this.alerts.filter(alert => alert.exportId === exportId);
  }

  hasAlertsForExport(exportId: string): boolean {
    return this.alerts.some(alert => alert.exportId === exportId);
  }

  getAlertCountForExport(exportId: string): number {
    return this.alerts.filter(alert => alert.exportId === exportId).length;
  }

  hasMultipleAlertsForExport(exportId: string): boolean {
    return this.getAlertCountForExport(exportId) > 1;
  }

  // Métodos auxiliares para tipos de alertas
  hasCriticalAlerts(): boolean {
    return this.alerts.some(alert => alert.type === 'critical');
  }

  hasWarningAlerts(): boolean {
    return this.alerts.some(alert => alert.type === 'warning');
  }

  hasInfoAlerts(): boolean {
    return this.alerts.some(alert => alert.type === 'info');
  }

  getCriticalAlertsCount(): number {
    return this.alerts.filter(alert => alert.type === 'critical').length;
  }

  getWarningAlertsCount(): number {
    return this.alerts.filter(alert => alert.type === 'warning').length;
  }

  getInfoAlertsCount(): number {
    return this.alerts.filter(alert => alert.type === 'info').length;
  }

  hasOnlyInfoAlerts(): boolean {
    return !this.hasCriticalAlerts() && !this.hasWarningAlerts() && this.hasInfoAlerts();
  }
}