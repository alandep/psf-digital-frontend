import { Component, OnInit, OnDestroy, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { Subject, takeUntil } from 'rxjs';

import { MAT_DIALOG_DATA, MatDialogRef, MatDialogModule } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatSnackBarModule, MatSnackBar } from '@angular/material/snack-bar';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatProgressBarModule } from '@angular/material/progress-bar';

import { DUE_SERVICE } from '../../../../services/due/due-service.token';
import { apiErrorMessage } from '../../../../services/finance/finance-utils';
import {
  DUE, DUE_TRANSITIONS, DueAIInsights, DueAttribute, DueAuditEntry, DueDocType, DueDocument,
  DueOcrResult, DueProduct, DueStatus, DueStatusOption, DueTimelineEvent, DueValidation, ValidationSeverity
} from '../../../../../types/due';
import { dueScoreColor, dueStatusColor, dueStatusIcon, saveBlob } from '../due-utils';
import { HasPermissionDirective } from '../../../../directives/has-permission.directive';
import { REFERENCIAS_SERVICE } from '../../../../services/referencias/referencias-service.token';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { cnpjValidator } from '../../../../shared/validators/br-document.validators';
import { InputMaskDirective } from '../../../../shared/directives/input-mask.directive';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { RefSelectComponent } from '../../../../shared/components/ref-autocomplete/ref-select.component';

export interface DueDetailDialogData {
  due: DUE;
  statuses: DueStatusOption[];
  /** Abre já no modo de edição. */
  edit?: boolean;
}

const MAX_UPLOAD_BYTES = 15 * 1024 * 1024;
const ALLOWED_TYPES = ['application/pdf', 'image/png', 'image/jpeg'];
const EDITABLE_STATUSES: DueStatus[] = ['RASCUNHO', 'VALIDACAO', 'PRONTO_ENVIO'];
const SEVERITY_ORDER: ValidationSeverity[] = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'];
const SEVERITY_LABEL: Record<ValidationSeverity, string> = {
  CRITICAL: 'Crítica', HIGH: 'Alta', MEDIUM: 'Média', LOW: 'Baixa'
};
const DOC_TYPE_LABEL: Record<DueDocType, string> = {
  COMMERCIAL_INVOICE: 'Invoice comercial',
  PACKING_LIST: 'Packing list',
  CERTIFICADO_ORIGEM: 'Certificado de origem',
  CERTIFICADO_FITOSSANITARIO: 'Certificado fitossanitário',
  BL_AWB: 'BL / AWB',
  CONTRATO: 'Contrato',
  OUTRO: 'Outro'
};
const DOC_STATUS_LABEL: Record<string, string> = {
  VALID: 'Válido', EXPIRED: 'Vencido', PENDING: 'Pendente', MISSING: 'Ausente'
};

@Component({
  selector: 'app-due-detail-dialog',
  standalone: true,
  imports: [
    CommonModule, FormsModule, ReactiveFormsModule,
    MatDialogModule, MatButtonModule, MatIconModule, MatTabsModule, MatTooltipModule,
    MatSnackBarModule, MatFormFieldModule, MatInputModule, MatSelectModule, MatCheckboxModule,
    MatProgressBarModule, HasPermissionDirective,
    InputMaskDirective, RefAutocompleteComponent, RefSelectComponent,
  ],
  templateUrl: './due-detail-dialog.component.html',
  styleUrls: ['./due-detail-dialog.component.scss']
})
export class DueDetailDialogComponent implements OnInit, OnDestroy {
  private readonly svc = inject(DUE_SERVICE);
  private readonly dialogRef = inject(MatDialogRef<DueDetailDialogComponent>);
  private readonly snackBar = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly fb = inject(FormBuilder);
  private readonly refs = inject(REFERENCIAS_SERVICE);
  private readonly data = inject<DueDetailDialogData>(MAT_DIALOG_DATA);
  private readonly destroy$ = new Subject<void>();

  due: DUE = this.data.due;
  private statuses = this.data.statuses ?? [];
  changed = false;

  // Dados gerais
  editing = !!this.data.edit;
  saving = false;
  conflict = false;
  form!: FormGroup;

  // Coleções
  products: DueProduct[] = [];
  attributes: DueAttribute[] = [];
  documents: DueDocument[] = [];
  validations: DueValidation[] = [];
  timeline: DueTimelineEvent[] = [];
  audit: DueAuditEntry[] = [];
  loadErrors: Record<string, string> = {};

  // Produtos / atributos
  savingItems = false;
  savingAttrs = false;
  suggestingAttrs = false;

  // Documentos / OCR
  docType: DueDocType = 'COMMERCIAL_INVOICE';
  docTypes = Object.keys(DOC_TYPE_LABEL) as DueDocType[];
  uploading = false;
  ocr: DueOcrResult | null = null;
  ocrDocName = '';
  selectedFields = new Set<string>();
  applying = false;

  // IA
  insights: DueAIInsights | null = null;
  insightsLoading = false;
  insightsMissing = false;
  insightsError = '';

  // Status / Siscomex
  statusPrompt: DueStatus | null = null;
  numeroOficialInput = '';
  statusBusy = false;
  syncing = false;
  siscomexNotConfigured = false;

  generalFields: { key: string; label: string; type?: string }[] = [
    { key: 'exporterName', label: 'Exportador' }, { key: 'exporterCnpj', label: 'CNPJ' },
    { key: 'importerName', label: 'Importador' }, { key: 'destinationCountry', label: 'País destino' },
    { key: 'portOrigin', label: 'Porto origem' }, { key: 'portDestination', label: 'Porto destino' },
    { key: 'incoterm', label: 'Incoterm' }, { key: 'transportMode', label: 'Modal de transporte' },
    { key: 'contractNumber', label: 'Contrato' }, { key: 'invoiceNumber', label: 'Invoice' },
    { key: 'currency', label: 'Moeda' }, { key: 'totalValue', label: 'Valor total', type: 'number' },
  ];

  // Cadastros de referência (combos)
  loadingRefs = true;
  paises: RefOption[] = [];
  clientes: RefOption[] = [];
  portosOrigem: RefOption[] = [];
  portosDestino: RefOption[] = [];
  incoterms: RefOption[] = [];
  modais: RefOption[] = [];
  moedas: RefOption[] = [];
  unidades: RefOption[] = [];

  productColumns = ['Produto', 'NCM', 'Qtd', 'Unid', 'Preço unit.', 'Valor total', 'Peso líq. (kg)', 'Peso bruto (kg)'];

  ngOnInit(): void {
    this.buildForm();
    this.loadRefs();
    this.loadAll();
  }

  /** Porto: o valor gravado é o nome (formato já usado pela DU-E); o código UN/LOCODE aparece no rótulo. */
  private static byName(l: RefOption[]): RefOption[] {
    return l.map((p) => ({ value: p.nome, nome: p.nome, codigo: p.codigo }));
  }

  private loadRefs(): void {
    const fail = (err: unknown) =>
      this.snackBar.open(apiErrorMessage(err, 'Erro ao carregar cadastros de referência'), 'Fechar', { duration: 5000 });
    const load = (o: import('rxjs').Observable<RefOption[]>, set: (v: RefOption[]) => void) =>
      o.pipe(takeUntil(this.destroy$)).subscribe({ next: set, error: fail });
    load(this.refs.paises(), (v) => { this.paises = v; this.loadDestinoPorts(); });
    load(this.refs.portos('ORIGEM'), (v) => (this.portosOrigem = DueDetailDialogComponent.byName(v)));
    load(this.refs.importadores(), (v) => (this.clientes = v));
    load(this.refs.incoterms(), (v) => (this.incoterms = v));
    load(this.refs.modais(), (v) => (this.modais = v));
    load(this.refs.unidades(), (v) => (this.unidades = v));
    load(this.refs.moedas(), (v) => { this.moedas = v; this.loadingRefs = false; });
    this.form.get('destinationCountry')?.valueChanges.pipe(takeUntil(this.destroy$))
      .subscribe(() => this.loadDestinoPorts());
  }

  /** Portos de destino filtrados pelo país escolhido (ISO2), quando houver. */
  private loadDestinoPorts(): void {
    const nome = this.form.get('destinationCountry')?.value as string | null;
    const iso = this.paises.find((p) => p.value === nome)?.codigo ?? undefined;
    this.refs.portos('DESTINO', iso || undefined).pipe(takeUntil(this.destroy$)).subscribe({
      next: (v) => (this.portosDestino = DueDetailDialogComponent.byName(v)),
      error: (err) => this.snackBar.open(apiErrorMessage(err, 'Erro ao carregar portos'), 'Fechar', { duration: 5000 })
    });
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  // ---------- Carga ----------

  private buildForm(): void {
    const d = this.due;
    this.form = this.fb.group({
      exporterName: [d.exporterName], exporterCnpj: [d.exporterCnpj, [cnpjValidator()]], importerName: [d.importerName],
      destinationCountry: [d.destinationCountry], portOrigin: [d.portOrigin], portDestination: [d.portDestination],
      incoterm: [d.incoterm], transportMode: [d.transportMode], contractNumber: [d.contractNumber],
      invoiceNumber: [d.invoiceNumber], currency: [d.currency], totalValue: [d.totalValue, [Validators.min(0)]],
    });
  }

  private loadAll(): void {
    const id = this.due.id;
    this.load('itens', this.svc.itens(id), (v) => (this.products = v));
    this.load('atributos', this.svc.atributos(id), (v) => (this.attributes = v));
    this.load('documentos', this.svc.documentos(id), (v) => (this.documents = v));
    this.loadValidations();
    this.load('timeline', this.svc.timeline(id), (v) => (this.timeline = v));
    this.load('auditoria', this.svc.auditoria(id), (v) => (this.audit = v));
    this.loadInsights();
  }

  private load<T>(key: string, obs: import('rxjs').Observable<T>, apply: (v: T) => void): void {
    obs.pipe(takeUntil(this.destroy$)).subscribe({
      next: (v) => { apply(v); delete this.loadErrors[key]; },
      error: (err) => (this.loadErrors[key] = apiErrorMessage(err, `Erro ao carregar ${key}`))
    });
  }

  private loadValidations(): void {
    this.load('validacoes', this.svc.validacoes(this.due.id), (v) => (this.validations = v));
  }

  private reloadDue(after?: () => void): void {
    this.svc.obter(this.due.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => { this.setDue(d); after?.(); },
      error: (err) => this.toast(apiErrorMessage(err, 'Erro ao recarregar a DU-E'), 'error')
    });
  }

  private setDue(d: DUE): void {
    this.due = d;
    this.changed = true;
    this.conflict = false;
    this.form.reset({
      exporterName: d.exporterName, exporterCnpj: d.exporterCnpj, importerName: d.importerName,
      destinationCountry: d.destinationCountry, portOrigin: d.portOrigin, portDestination: d.portDestination,
      incoterm: d.incoterm, transportMode: d.transportMode, contractNumber: d.contractNumber,
      invoiceNumber: d.invoiceNumber, currency: d.currency, totalValue: d.totalValue,
    });
  }

  close(): void {
    this.dialogRef.close(this.changed ? 'refresh' : undefined);
  }

  // ---------- Dados gerais ----------

  get canEdit(): boolean { return EDITABLE_STATUSES.includes(this.due.status); }

  startEdit(): void { this.editing = true; }

  cancelEdit(): void {
    this.editing = false;
    this.setDueFormOnly();
  }

  private setDueFormOnly(): void {
    const keep = this.changed;
    this.setDue(this.due);
    this.changed = keep;
  }

  saveGeneral(): void {
    this.saving = true;
    this.svc.atualizar(this.due.id, { ...this.form.value, version: this.due.version })
      .pipe(takeUntil(this.destroy$)).subscribe({
        next: (d) => {
          this.setDue(d);
          this.saving = false;
          this.editing = false;
          this.loadValidations();
          this.load('timeline', this.svc.timeline(d.id), (v) => (this.timeline = v));
          this.load('auditoria', this.svc.auditoria(d.id), (v) => (this.audit = v));
          this.toast('DU-E atualizada', 'success');
        },
        error: (err: Error & { status?: number }) => {
          this.saving = false;
          if (err?.status === 409) {
            this.conflict = true;
            this.toast('A DU-E foi alterada por outro usuário. Recarregue para continuar.', 'error');
          } else {
            this.toast(apiErrorMessage(err, 'Erro ao salvar a DU-E'), 'error');
          }
        }
      });
  }

  reloadAfterConflict(): void {
    this.reloadDue(() => { this.editing = false; });
  }

  // ---------- Produtos ----------

  addProduct(): void {
    this.products = [...this.products, {
      productName: '', ncm: '', quantity: 0, unit: 'KG', unitPrice: 0, totalValue: 0,
      linkedLots: [], netWeightKg: 0, grossWeightKg: 0
    }];
  }

  unidadeConhecida(u: string): boolean { return this.unidades.some((o) => o.value === u); }

  removeProduct(i: number): void {
    this.products = this.products.filter((_, idx) => idx !== i);
  }

  recalcTotal(p: DueProduct): void {
    p.totalValue = Math.round((Number(p.quantity) || 0) * (Number(p.unitPrice) || 0) * 100) / 100;
  }

  saveProducts(): void {
    this.savingItems = true;
    this.svc.salvarItens(this.due.id, this.products).pipe(takeUntil(this.destroy$)).subscribe({
      next: (v) => {
        this.products = v;
        this.savingItems = false;
        this.changed = true;
        this.toast('Itens salvos', 'success');
        this.reloadDue();
        this.loadValidations();
      },
      error: (err) => { this.savingItems = false; this.toast(apiErrorMessage(err, 'Erro ao salvar itens'), 'error'); }
    });
  }

  // ---------- Atributos ----------

  addAttribute(): void {
    this.attributes = [...this.attributes, {
      ncm: this.products[0]?.ncm ?? '', attributeName: '', attributeValue: '',
      required: false, aiSuggested: false, aiConfidence: null, source: 'USUARIO'
    }];
  }

  removeAttribute(i: number): void {
    this.attributes = this.attributes.filter((_, idx) => idx !== i);
  }

  saveAttributes(): void {
    this.savingAttrs = true;
    this.svc.salvarAtributos(this.due.id, this.attributes).pipe(takeUntil(this.destroy$)).subscribe({
      next: (v) => {
        this.attributes = v;
        this.savingAttrs = false;
        this.changed = true;
        this.loadValidations();
        this.toast('Atributos salvos', 'success');
      },
      error: (err) => { this.savingAttrs = false; this.toast(apiErrorMessage(err, 'Erro ao salvar atributos'), 'error'); }
    });
  }

  suggestAttributes(): void {
    this.suggestingAttrs = true;
    this.svc.sugerirAtributosIa(this.due.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: () => {
        this.suggestingAttrs = false;
        this.changed = true;
        this.load('atributos', this.svc.atributos(this.due.id), (v) => (this.attributes = v));
        this.toast('Sugestões da IA adicionadas. Revise e salve.', 'success');
      },
      error: (err) => { this.suggestingAttrs = false; this.toast(apiErrorMessage(err, 'Erro ao sugerir atributos com IA'), 'error'); }
    });
  }

  // ---------- Documentos / OCR ----------

  onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    if (!ALLOWED_TYPES.includes(file.type)) {
      this.toast('Tipo de arquivo não permitido. Envie PDF, PNG ou JPEG.', 'error');
      return;
    }
    if (file.size > MAX_UPLOAD_BYTES) {
      this.toast('Arquivo maior que 15 MB.', 'error');
      return;
    }
    this.uploading = true;
    this.ocr = null;
    this.svc.enviarDocumento(this.due.id, file, this.docType).pipe(takeUntil(this.destroy$)).subscribe({
      next: (res) => {
        this.uploading = false;
        this.changed = true;
        this.ocrDocName = file.name;
        this.ocr = res.ocr ?? null;
        this.selectedFields = new Set();
        this.load('documentos', this.svc.documentos(this.due.id), (v) => (this.documents = v));
        this.loadValidations();
        this.toast(this.ocr ? 'Documento enviado e analisado por OCR' : 'Documento enviado', 'success');
      },
      error: (err) => { this.uploading = false; this.toast(apiErrorMessage(err, 'Erro ao enviar documento'), 'error'); }
    });
  }

  toggleField(campo: string, checked: boolean): void {
    const next = new Set(this.selectedFields);
    if (checked) next.add(campo); else next.delete(campo);
    this.selectedFields = next;
  }

  applySelected(): void {
    if (this.selectedFields.size === 0) return;
    this.applying = true;
    this.svc.aplicarSugestoes(this.due.id, [...this.selectedFields]).pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => {
        this.applying = false;
        this.setDue(d);
        this.ocr = null;
        this.selectedFields = new Set();
        this.load('itens', this.svc.itens(d.id), (v) => (this.products = v));
        this.loadValidations();
        this.load('auditoria', this.svc.auditoria(d.id), (v) => (this.audit = v));
        this.toast('Sugestões aplicadas', 'success');
      },
      error: (err) => { this.applying = false; this.toast(apiErrorMessage(err, 'Erro ao aplicar sugestões'), 'error'); }
    });
  }

  downloadDoc(d: DueDocument): void {
    this.svc.downloadDocumento(this.due.id, d.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (r) => window.open(r.url, '_blank', 'noopener'),
      error: (err) => this.toast(apiErrorMessage(err, 'Erro ao gerar link de download'), 'error')
    });
  }

  // ---------- Validação ----------

  get validationGroups(): { severity: ValidationSeverity; label: string; items: DueValidation[] }[] {
    return SEVERITY_ORDER
      .map((s) => ({ severity: s, label: SEVERITY_LABEL[s], items: this.validations.filter((v) => v.severity === s) }))
      .filter((g) => g.items.length > 0);
  }

  // ---------- IA ----------

  private loadInsights(): void {
    this.insightsLoading = true;
    this.insightsError = '';
    this.svc.insights(this.due.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (i) => { this.insights = i; this.insightsMissing = false; this.insightsLoading = false; },
      error: (err: Error & { status?: number }) => {
        this.insightsLoading = false;
        if (err?.status === 404) this.insightsMissing = true;
        else this.insightsError = apiErrorMessage(err, 'Erro ao carregar análise da IA');
      }
    });
  }

  generateInsights(): void {
    this.insightsLoading = true;
    this.insightsError = '';
    this.svc.gerarInsights(this.due.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (i) => {
        this.insights = i;
        this.insightsMissing = false;
        this.insightsLoading = false;
        this.changed = true;
        this.reloadDue();
      },
      error: (err) => { this.insightsLoading = false; this.insightsError = apiErrorMessage(err, 'Erro ao gerar análise com IA'); }
    });
  }

  // ---------- Status / Siscomex ----------

  get nextStatuses(): DueStatus[] { return DUE_TRANSITIONS[this.due.status] ?? []; }

  requestStatus(s: DueStatus): void {
    if (s === 'ENVIADO') {
      this.statusPrompt = s;
      this.numeroOficialInput = this.due.numeroOficial ?? '';
      return;
    }
    this.applyStatus(s);
  }

  confirmEnviado(): void {
    const n = this.numeroOficialInput.trim();
    if (!n) return;
    this.applyStatus('ENVIADO', n);
  }

  private applyStatus(status: DueStatus, numeroOficial?: string): void {
    this.statusBusy = true;
    this.svc.alterarStatus(this.due.id, { status, ...(numeroOficial ? { numeroOficial } : {}) })
      .pipe(takeUntil(this.destroy$)).subscribe({
        next: (d) => {
          this.statusBusy = false;
          this.statusPrompt = null;
          this.setDue(d);
          this.editing = false;
          this.load('timeline', this.svc.timeline(d.id), (v) => (this.timeline = v));
          this.load('auditoria', this.svc.auditoria(d.id), (v) => (this.audit = v));
          this.toast(`Status alterado para ${d.statusLabel}`, 'success');
        },
        error: (err) => { this.statusBusy = false; this.toast(apiErrorMessage(err, 'Erro ao alterar o status'), 'error'); }
      });
  }

  syncSiscomex(): void {
    if (!this.due.numeroOficial) return;
    this.syncing = true;
    this.siscomexNotConfigured = false;
    this.svc.sincronizarSiscomex(this.due.id, this.due.numeroOficial).pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => {
        this.syncing = false;
        this.setDue(d);
        this.load('timeline', this.svc.timeline(d.id), (v) => (this.timeline = v));
        this.load('auditoria', this.svc.auditoria(d.id), (v) => (this.audit = v));
        this.toast('Sincronização com o Siscomex concluída', 'success');
      },
      error: (err: Error & { code?: string }) => {
        this.syncing = false;
        if (err?.code === 'NOT_CONFIGURED') this.siscomexNotConfigured = true;
        this.toast(apiErrorMessage(err, 'Erro na sincronização com o Siscomex'), 'error');
      }
    });
  }

  goToIntegrations(): void {
    this.dialogRef.close(this.changed ? 'refresh' : undefined);
    this.router.navigate(['/home-logged/integracoes/status']);
  }

  downloadPdf(): void {
    this.svc.pdf(this.due.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => saveBlob(d.blob, d.filename),
      error: (err) => this.toast(apiErrorMessage(err, 'Erro ao baixar o PDF'), 'error')
    });
  }

  downloadXml(): void {
    this.svc.xml(this.due.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => saveBlob(d.blob, d.filename),
      error: (err) => this.toast(apiErrorMessage(err, 'Erro ao baixar o XML'), 'error')
    });
  }

  // ---------- Apresentação ----------

  statusLabel(s: DueStatus): string {
    return this.statuses.find((o) => o.value === s)?.label ?? s;
  }
  docTypeLabel(t: DueDocType): string { return DOC_TYPE_LABEL[t] ?? t; }
  docStatusLabel(s: string): string { return DOC_STATUS_LABEL[s] ?? s; }
  docStatusColor(s: string): string {
    return s === 'VALID' ? 'green' : s === 'EXPIRED' ? 'red' : s === 'PENDING' ? 'orange' : 'grey';
  }
  getStatusColor(s: DueStatus): string { return dueStatusColor(s); }
  getStatusIcon(s: DueStatus): string { return dueStatusIcon(s); }
  getScoreColor(n: number | null | undefined): string { return dueScoreColor(n); }
  severityColor(s: string): string {
    return s === 'CRITICAL' ? 'red' : s === 'HIGH' ? 'orange' : s === 'MEDIUM' ? 'yellow' : 'green';
  }
  validationColor(s: string): string { return s === 'pass' ? 'green' : s === 'fail' ? 'red' : 'orange'; }
  validationIcon(s: string): string { return s === 'pass' ? 'check_circle' : s === 'fail' ? 'cancel' : 'warning'; }

  formatDate(date: string | null | undefined): string {
    if (!date) return '-';
    const d = new Date(date);
    return isNaN(d.getTime()) ? '-' : d.toLocaleDateString('pt-BR');
  }

  formatDateTime(date: string | null | undefined): string {
    if (!date) return '-';
    const d = new Date(date);
    return isNaN(d.getTime()) ? '-' : d.toLocaleString('pt-BR');
  }

  formatCurrency(value: number | null | undefined, currency: string = this.due.currency || 'USD'): string {
    if (value === null || value === undefined) return '-';
    try {
      return new Intl.NumberFormat('pt-BR', { style: 'currency', currency }).format(value);
    } catch {
      return String(value);
    }
  }

  private toast(message: string, type: 'success' | 'error' | 'info' = 'info'): void {
    this.snackBar.open(message, 'Fechar', {
      duration: type === 'error' ? 5000 : 3000,
      panelClass: [`snackbar-${type}`]
    });
  }
}
