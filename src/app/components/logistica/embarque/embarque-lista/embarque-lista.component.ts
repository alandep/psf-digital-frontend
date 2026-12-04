import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { debounceTime } from 'rxjs';

import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatMenuModule } from '@angular/material/menu';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MAT_DATE_LOCALE } from '@angular/material/core';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';

import { LOGISTICS_SERVICE } from '../../../../services/logistics/logistics-service.token';
import { ILogisticsService } from '../../../../services/logistics/logistics-service.interface';
import {
  Embarque,
  EmbarqueAlerta,
  EmbarqueListaFiltros,
  EmbarqueResumo,
  OpcaoReferencia,
  ShipmentStatus,
  TrackingStatus
} from '../../../../../types/embarque';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { DATE_LOCALE, formatDateBr, isoToBrText, toIsoDate } from '../../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import { ConfirmarAcaoDialogComponent, ConfirmDialogData } from '../../../admin/usuarios/confirmar-acao-dialog/confirmar-acao-dialog.component';
import { HasPermissionDirective } from '../../../../directives/has-permission.directive';

export const STATUS_EMBARQUE_OPCOES: { value: ShipmentStatus; label: string }[] = [
  { value: 'PLANEJADO', label: 'Planejado' },
  { value: 'EM_TRANSITO', label: 'Em Trânsito' },
  { value: 'ENTREGUE', label: 'Entregue' },
  { value: 'CANCELADO', label: 'Cancelado' }
];

export const STATUS_TRACKING_OPCOES: { value: TrackingStatus; label: string }[] = [
  { value: 'On Time', label: 'No Prazo' },
  { value: 'Risk', label: 'Em Risco' },
  { value: 'Delayed', label: 'Atrasado' }
];

const toRef = (o: OpcaoReferencia): RefOption => ({ value: o.id, nome: o.nome });

@Component({
  selector: 'app-embarque-lista',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatCardModule,
    MatButtonModule,
    MatIconModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    MatPaginatorModule,
    MatProgressSpinnerModule,
    MatProgressBarModule,
    MatTooltipModule,
    MatMenuModule,
    MatDatepickerModule,
    MatDialogModule,
    MatSnackBarModule,
    RefAutocompleteComponent,
    HasPermissionDirective
  ],
  providers: [
    ...PT_BR_DATE_PROVIDERS,
    { provide: MAT_DATE_LOCALE, useValue: DATE_LOCALE }
  ],
  templateUrl: './embarque-lista.component.html',
  styleUrls: ['./embarque-lista.component.scss']
})
export class EmbarqueListaComponent implements OnInit {
  private readonly service = inject<ILogisticsService>(LOGISTICS_SERVICE);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  readonly statusEmbarqueOpcoes = STATUS_EMBARQUE_OPCOES;
  readonly statusTrackingOpcoes = STATUS_TRACKING_OPCOES;

  embarques: Embarque[] = [];
  resumo: EmbarqueResumo | null = null;
  alertas: EmbarqueAlerta[] = [];

  loading = false;
  exporting = false;
  errorMessage: string | null = null;

  pageIndex = 0;
  pageSize = 25;
  readonly pageSizeOptions = [10, 25, 50, 100];
  totalElements = 0;

  exportadores: RefOption[] = [];
  commodities: RefOption[] = [];
  portos: RefOption[] = [];
  opcoesLoading = true;

  readonly searchForm = new FormGroup({
    shipmentStatus: new FormControl<ShipmentStatus | ''>('', { nonNullable: true }),
    trackingStatus: new FormControl<TrackingStatus | ''>('', { nonNullable: true }),
    exportador: new FormControl<string>('', { nonNullable: true }),
    commodity: new FormControl<string>('', { nonNullable: true }),
    portoOrigem: new FormControl<string>('', { nonNullable: true }),
    portoDestino: new FormControl<string>('', { nonNullable: true }),
    dataInicio: new FormControl<Date | null>(null),
    dataFim: new FormControl<Date | null>(null)
  });

  readonly displayedColumns: string[] = [
    'shipmentNumber',
    'exporter',
    'importer',
    'commodity',
    'vessel',
    'containers',
    'ports',
    'etd',
    'eta',
    'shipmentStatus',
    'trackingStatus',
    'delayRiskScore',
    'updatedAt',
    'actions'
  ];

  get intervaloInvalido(): boolean {
    const { dataInicio, dataFim } = this.searchForm.getRawValue();
    return !!dataInicio && !!dataFim && dataInicio.getTime() > dataFim.getTime();
  }

  ngOnInit(): void {
    this.carregarOpcoes();
    this.loadEmbarques();
    this.searchForm.valueChanges
      .pipe(debounceTime(300), takeUntilDestroyed(this.destroyRef))
      .subscribe(() => {
        this.pageIndex = 0;
        this.loadEmbarques();
      });
  }

  private carregarOpcoes(): void {
    let pendentes = 3;
    const fim = () => { if (--pendentes === 0) this.opcoesLoading = false; };
    this.service.opcoesExportadores().subscribe({
      next: (l) => { this.exportadores = l.map(toRef); fim(); },
      error: () => fim()
    });
    this.service.opcoesCommodities().subscribe({
      next: (l) => { this.commodities = l.map(toRef); fim(); },
      error: () => fim()
    });
    this.service.opcoesPortos().subscribe({
      next: (l) => { this.portos = l.map(toRef); fim(); },
      error: () => fim()
    });
  }

  private buildFiltros(comPaginacao: boolean): EmbarqueListaFiltros {
    const v = this.searchForm.getRawValue();
    const f: EmbarqueListaFiltros = {};
    if (v.shipmentStatus) f.shipmentStatus = v.shipmentStatus;
    if (v.trackingStatus) f.trackingStatus = v.trackingStatus;
    if (v.exportador) f.exportador = v.exportador;
    if (v.commodity) f.commodity = v.commodity;
    if (v.portoOrigem) f.portoOrigem = v.portoOrigem;
    if (v.portoDestino) f.portoDestino = v.portoDestino;
    const ini = toIsoDate(v.dataInicio);
    const fim = toIsoDate(v.dataFim);
    if (ini) f.dataInicio = ini;
    if (fim) f.dataFim = fim;
    if (comPaginacao) {
      f.page = this.pageIndex;
      f.size = this.pageSize;
    }
    return f;
  }

  loadEmbarques(): void {
    if (this.intervaloInvalido) {
      return;
    }
    this.loading = true;
    this.errorMessage = null;
    this.service.listarEmbarques(this.buildFiltros(true)).subscribe({
      next: (lista) => {
        this.embarques = lista.items ?? [];
        this.resumo = lista.resumo ?? null;
        this.alertas = lista.alertas ?? [];
        this.totalElements = lista.totalElements ?? 0;
        this.pageIndex = lista.page ?? this.pageIndex;
        this.loading = false;
      },
      error: (err: Error) => {
        this.embarques = [];
        this.resumo = null;
        this.alertas = [];
        this.totalElements = 0;
        this.errorMessage = err?.message || 'Não foi possível carregar os embarques.';
        this.loading = false;
      }
    });
  }

  refreshData(): void {
    this.loadEmbarques();
  }

  onPage(e: PageEvent): void {
    this.pageIndex = e.pageIndex;
    this.pageSize = e.pageSize;
    this.loadEmbarques();
  }

  clearFilters(): void {
    this.searchForm.reset({
      shipmentStatus: '',
      trackingStatus: '',
      exportador: '',
      commodity: '',
      portoOrigem: '',
      portoDestino: '',
      dataInicio: null,
      dataFim: null
    }, { emitEvent: false });
    this.pageIndex = 0;
    this.loadEmbarques();
  }

  get temFiltros(): boolean {
    const v = this.searchForm.getRawValue();
    return Object.values(v).some((x) => x !== '' && x !== null);
  }

  // --- Exportação (blob) ---
  exportar(formato: 'csv' | 'pdf'): void {
    if (this.exporting || this.loading) {
      return;
    }
    this.exporting = true;
    const filtros = this.buildFiltros(false);
    const req = formato === 'csv'
      ? this.service.exportarRelatorioCsv(filtros)
      : this.service.exportarRelatorioPdf(filtros);
    req.subscribe({
      next: (blob) => {
        this.baixar(blob, `embarques.${formato}`);
        this.exporting = false;
      },
      error: (err: Error) => {
        this.exporting = false;
        this.notify(err?.message || 'Erro ao exportar o relatório.');
      }
    });
  }

  private baixar(blob: Blob, nome: string): void {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = nome;
    a.click();
    URL.revokeObjectURL(url);
  }

  // --- Navegação e ações ---
  createEmbarque(): void {
    this.router.navigate(['/home-logged/logistica/embarque/novo']);
  }

  editEmbarque(e: Embarque): void {
    this.router.navigate(['/home-logged/logistica/embarque/editar', e.id]);
  }

  viewEmbarque(e: { id: string }): void {
    this.router.navigate(['/home-logged/logistica/embarque/detalhes', e.id]);
  }

  generateDocuments(e: Embarque): void {
    this.service.gerarDocumentos(e.id).subscribe({
      next: (r) => this.notify(
        `Documentos do embarque ${e.shipmentNumber}: ${r.criados.length} criado(s), `
        + `${r.reutilizados.length} reutilizado(s), ${r.omitidos.length} omitido(s).`),
      error: (err: Error) => this.notify(err?.message || 'Erro ao gerar documentos.')
    });
  }

  deleteEmbarque(e: Embarque): void {
    const data: ConfirmDialogData = {
      title: 'Excluir Embarque',
      message: `Confirma a exclusão do embarque ${e.shipmentNumber}? Esta ação não poderá ser desfeita.`,
      icon: 'delete',
      iconColor: '#f44336',
      confirmText: 'Excluir',
      confirmColor: 'warn'
    };
    this.dialog.open(ConfirmarAcaoDialogComponent, { width: '420px', data })
      .afterClosed().subscribe((confirmed: boolean) => {
        if (!confirmed) return;
        this.loading = true;
        this.service.deleteEmbarque(e.id).subscribe({
          next: () => {
            this.notify(`Embarque ${e.shipmentNumber} excluído com sucesso.`);
            if (this.embarques.length === 1 && this.pageIndex > 0) this.pageIndex--;
            this.loadEmbarques();
          },
          error: (err: Error) => {
            this.loading = false;
            this.notify(err?.message || 'Erro ao excluir o embarque.');
          }
        });
      });
  }

  private notify(message: string): void {
    this.snackBar.open(message, 'Fechar', { duration: 5000, horizontalPosition: 'right', verticalPosition: 'top' });
  }

  // --- Apresentação ---
  statusLabel(status: string | null | undefined): string {
    return STATUS_EMBARQUE_OPCOES.find((o) => o.value === status)?.label ?? (status || '-');
  }

  trackingLabel(status: string | null | undefined): string {
    return STATUS_TRACKING_OPCOES.find((o) => o.value === status)?.label ?? (status || '-');
  }

  getStatusChipClass(status: string): string {
    switch (status) {
      case 'PLANEJADO': return 'status-planned';
      case 'EM_TRANSITO': return 'status-in-transit';
      case 'ENTREGUE': return 'status-delivered';
      case 'CANCELADO': return 'status-cancelled';
      default: return 'status-default';
    }
  }

  getTrackingChipClass(status: string): string {
    switch (status) {
      case 'On Time': return 'tracking-on-time';
      case 'Delayed': return 'tracking-delayed';
      case 'Risk': return 'tracking-risk';
      default: return 'tracking-default';
    }
  }

  getRiskScoreClass(score?: number | null): string {
    if (score == null) return 'text-muted';
    if (score < 20) return 'text-success';
    if (score < 50) return 'text-warning';
    return 'text-danger';
  }

  alertaIcon(tipo: string): string {
    switch (tipo) {
      case 'ETA_VENCIDA': return 'event_busy';
      case 'ATRASO': return 'schedule';
      case 'DOCUMENTOS_PENDENTES': return 'assignment_late';
      case 'CERTIFICADO_VENCIDO': return 'verified_user';
      default: return 'notification_important';
    }
  }

  recordEntries(r: Record<string, number> | undefined | null): { chave: string; valor: number }[] {
    return Object.entries(r ?? {}).map(([chave, valor]) => ({ chave, valor }));
  }

  formatQuantity(quantity: number, unit: string): string {
    return `${(quantity ?? 0).toLocaleString('pt-BR')} ${unit ?? ''}`.trim();
  }

  formatDate(iso?: string | null): string {
    return isoToBrText(iso) || '-';
  }

  formatDateTime(iso?: string | null): string {
    if (!iso) return '-';
    const d = new Date(iso);
    if (isNaN(d.getTime())) return '-';
    return `${formatDateBr(d)} ${d.toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' })}`;
  }

  trackById(_: number, item: Embarque): string {
    return item.id;
  }
}
