import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatDialogModule, MatDialogRef, MAT_DIALOG_DATA } from '@angular/material/dialog';
import {
  ContainerDocKind,
  ContainersHttpService,
  containerErrorMessage,
} from '../../../../services/logistics/containers-http.service';
import {
  CONTAINER_STATUS_LABELS,
  CONTAINER_STATUS_VALUES,
  ContainerArquivo,
  ContainerDetalhe,
  ContainerIa,
  ContainerOcrResultado,
  ContainerStatus,
  EquipmentType,
} from '../../../../../types/containers';
import { parseIsoDate, toIsoDate } from '../../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';

export interface ContainerDetailDialogData {
  containerId: string;
  /** Permissão `edit` na tela: habilita mudança de status, upload e aplicação de OCR. */
  canEdit?: boolean;
}

const TIPO_LABELS: Record<EquipmentType, string> = {
  DRY: 'Dry',
  REEFER: 'Reefer',
  OPEN_TOP: 'Open Top',
  FLAT_RACK: 'Flat Rack',
  TANK: 'Tank',
};

const DOC_LABELS: Record<string, string> = {
  BILL_OF_LADING: 'Bill of Lading',
  PACKING_LIST: 'Packing List',
  COMMERCIAL_INVOICE: 'Commercial Invoice',
  OUTRO: 'Outro',
};

const CAMPO_LABELS: Record<string, string> = {
  vesselId: 'Navio',
  originPortId: 'Porto de origem',
  destinationPortId: 'Porto de destino',
  shipperId: 'Shipper',
  consigneeId: 'Consignee',
};

/** Status que exigem a data do evento (contrato, seção "Mudança de status e datas"). */
const STATUS_COM_DATA: ReadonlySet<ContainerStatus> = new Set<ContainerStatus>([
  'GATE_IN', 'CARREGADO', 'CHEGOU', 'GATE_OUT', 'DEVOLVIDO',
]);

@Component({
  selector: 'app-container-detail-dialog',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatButtonModule,
    MatIconModule,
    MatTabsModule,
    MatTooltipModule,
    MatProgressBarModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatCheckboxModule,
    MatDatepickerModule,
    MatDialogModule,
  ],
  providers: PT_BR_DATE_PROVIDERS,
  templateUrl: './container-detail-dialog.component.html',
  styleUrls: ['./container-detail-dialog.component.scss'],
})
export class ContainerDetailDialogComponent implements OnInit {
  private readonly svc = inject(ContainersHttpService);
  private readonly dialogRef = inject(MatDialogRef<ContainerDetailDialogComponent, boolean>);
  private readonly destroyRef = inject(DestroyRef);
  readonly data = inject<ContainerDetailDialogData>(MAT_DIALOG_DATA);

  readonly statusValues = CONTAINER_STATUS_VALUES;
  readonly docKinds: readonly ContainerDocKind[] = ['BILL_OF_LADING', 'PACKING_LIST', 'COMMERCIAL_INVOICE', 'OUTRO'];

  container: ContainerDetalhe | null = null;
  carregando = true;
  erro = '';
  alterado = false;

  // Mudança de status
  readonly statusForm = new FormGroup({
    status: new FormControl<ContainerStatus | ''>('', { nonNullable: true, validators: [Validators.required] }),
    date: new FormControl<Date | null>(null),
  });
  salvandoStatus = false;
  statusErro = '';

  // IA
  ia: ContainerIa | null = null;
  iaCarregando = false;
  iaErro = '';

  // Anexos e OCR
  arquivos: ContainerArquivo[] = [];
  arquivosCarregando = false;
  arquivosErro = '';
  docKind: ContainerDocKind = 'BILL_OF_LADING';
  enviando = false;
  uploadErro = '';
  ocrEmAndamento: string | null = null;
  ocrErro = '';
  ocr: ContainerOcrResultado | null = null;
  /** Campos de sugestão marcados pelo usuário para aplicação explícita. */
  camposAceitos = new Set<string>();
  aplicando = false;

  get podeEditar(): boolean {
    return !!this.data.canEdit;
  }

  get statusExigeData(): boolean {
    const s = this.statusForm.controls.status.value;
    return s !== '' && STATUS_COM_DATA.has(s);
  }

  ngOnInit(): void {
    this.carregar();
  }

  carregar(): void {
    this.carregando = true;
    this.erro = '';
    this.svc.obter(this.data.containerId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (c) => {
        this.container = c;
        this.ia = c.ia ?? null;
        this.carregando = false;
        this.statusForm.controls.status.setValue(c.status, { emitEvent: false });
      },
      error: (e: unknown) => {
        this.erro = containerErrorMessage(e, 'Não foi possível carregar o container.');
        this.carregando = false;
      },
    });
    this.carregarArquivos();
  }

  fechar(): void {
    this.dialogRef.close(this.alterado);
  }

  // --- Status ---
  mudarStatus(): void {
    const c = this.container;
    const v = this.statusForm.getRawValue();
    if (!c || !v.status || this.salvandoStatus) return;
    const exigeData = STATUS_COM_DATA.has(v.status);
    if (exigeData && !v.date) {
      this.statusForm.controls.date.markAsTouched();
      this.statusErro = 'Informe a data do evento (dd/MM/aaaa).';
      return;
    }
    this.salvandoStatus = true;
    this.statusErro = '';
    this.svc
      .mudarStatus(c.id, { status: v.status, date: exigeData ? (toIsoDate(v.date) ?? undefined) : undefined, version: c.version })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (novo) => {
          this.container = { ...novo, ia: this.ia ?? novo.ia };
          this.alterado = true;
          this.salvandoStatus = false;
          this.statusForm.controls.date.reset(null);
        },
        error: (e: unknown) => {
          this.statusErro = containerErrorMessage(e, 'Não foi possível alterar o status.');
          this.salvandoStatus = false;
        },
      });
  }

  // --- IA ---
  gerarIa(): void {
    if (!this.container) return;
    this.iaCarregando = true;
    this.iaErro = '';
    this.svc.ia(this.container.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => { this.ia = r; this.iaCarregando = false; },
      error: (e: unknown) => {
        this.iaErro = containerErrorMessage(e, 'Não foi possível gerar o resumo de IA.');
        this.iaCarregando = false;
      },
    });
  }

  // --- Anexos ---
  carregarArquivos(): void {
    this.arquivosCarregando = true;
    this.arquivosErro = '';
    this.svc.arquivos(this.data.containerId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.arquivos = l ?? []; this.arquivosCarregando = false; },
      error: (e: unknown) => {
        this.arquivosErro = containerErrorMessage(e, 'Não foi possível carregar os anexos.');
        this.arquivosCarregando = false;
      },
    });
  }

  onArquivoSelecionado(ev: Event): void {
    const input = ev.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file || !this.container) return;
    this.enviando = true;
    this.uploadErro = '';
    this.svc.enviarArquivo(this.container.id, file, this.docKind).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.enviando = false; this.carregarArquivos(); },
      error: (e: unknown) => {
        this.uploadErro = containerErrorMessage(e, 'Não foi possível enviar o arquivo.');
        this.enviando = false;
      },
    });
  }

  baixar(a: ContainerArquivo): void {
    if (!this.container) return;
    this.svc.baixarArquivo(this.container.id, a.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => window.open(d.url, '_blank', 'noopener'),
      error: (e: unknown) => (this.arquivosErro = containerErrorMessage(e, 'Não foi possível baixar o arquivo.')),
    });
  }

  podeOcr(a: ContainerArquivo): boolean {
    return this.podeEditar && a.docKind === 'BILL_OF_LADING';
  }

  executarOcr(a: ContainerArquivo): void {
    if (!this.container) return;
    this.ocrEmAndamento = a.id;
    this.ocrErro = '';
    this.ocr = null;
    this.camposAceitos.clear();
    this.svc.executarOcr(this.container.id, a.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => { this.ocr = r; this.ocrEmAndamento = null; this.carregarArquivos(); },
      error: (e: unknown) => {
        this.ocrErro = containerErrorMessage(e, 'Não foi possível executar o OCR. O arquivo foi mantido.');
        this.ocrEmAndamento = null;
      },
    });
  }

  alternarCampo(campo: string, marcado: boolean): void {
    if (marcado) this.camposAceitos.add(campo);
    else this.camposAceitos.delete(campo);
  }

  /** Aplica somente os campos que o usuário aceitou; nada é gravado automaticamente. */
  aplicarOcr(): void {
    const c = this.container;
    const o = this.ocr;
    if (!c || !o || this.camposAceitos.size === 0 || this.aplicando) return;
    this.aplicando = true;
    this.ocrErro = '';
    this.svc
      .aplicarOcr(c.id, o.arquivoId, { campos: Array.from(this.camposAceitos), version: c.version })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (novo) => {
          this.container = { ...novo, ia: this.ia ?? novo.ia };
          this.alterado = true;
          this.ocr = null;
          this.camposAceitos.clear();
          this.aplicando = false;
        },
        error: (e: unknown) => {
          this.ocrErro = containerErrorMessage(e, 'Não foi possível aplicar as sugestões.');
          this.aplicando = false;
        },
      });
  }

  // --- Apresentação ---
  motivo(campo: string, padrao = 'Sem dados'): string {
    return this.container?.demurrage?.semDados?.[campo] ?? padrao;
  }

  getStatusLabel(status: ContainerStatus): string {
    return CONTAINER_STATUS_LABELS[status] ?? status;
  }

  getStatusColor(status: ContainerStatus): string {
    const map: Record<ContainerStatus, string> = {
      RESERVADO: 'status-booked',
      GATE_IN: 'status-gatein',
      CARREGADO: 'status-loaded',
      EM_TRANSITO: 'status-transit',
      CHEGOU: 'status-arrived',
      GATE_OUT: 'status-gateout',
      DEVOLVIDO: 'status-returned',
      RETIDO: 'status-detained',
    };
    return map[status] ?? '';
  }

  getTypeLabel(type: EquipmentType | undefined): string {
    return type ? (TIPO_LABELS[type] ?? type) : 'Sem dados';
  }

  docLabel(kind: string): string {
    return DOC_LABELS[kind] ?? kind;
  }

  campoLabel(campo: string): string {
    return CAMPO_LABELS[campo] ?? campo;
  }

  formatCurrency(value: number | undefined | null): string {
    return value === undefined || value === null
      ? ''
      : new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'USD' }).format(value);
  }

  /** Datas do contrato chegam como aaaa-MM-dd; usa data local para não deslocar por fuso. */
  formatDate(iso: string | undefined | null): string {
    const d = parseIsoDate(iso);
    return d ? d.toLocaleDateString('pt-BR') : '';
  }

  formatDateTime(iso: string | undefined | null): string {
    if (!iso) return '';
    const d = new Date(iso);
    return isNaN(d.getTime()) ? '' : d.toLocaleString('pt-BR');
  }

  formatKb(bytes: number): string {
    return `${(bytes / 1024).toLocaleString('pt-BR', { maximumFractionDigits: 1 })} KB`;
  }

  formatConfianca(v: number): string {
    return `${Math.round(v * 100)}%`;
  }
}
