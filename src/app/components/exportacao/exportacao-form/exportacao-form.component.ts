import { Component, OnInit, Inject, ViewChild, Optional, inject } from '@angular/core';
import { FormBuilder, FormGroup, Validators } from '@angular/forms';
import { MatDialog, MatDialogRef, MAT_DIALOG_DATA } from '@angular/material/dialog';
import { MatStepper } from '@angular/material/stepper';
import { Router, ActivatedRoute } from '@angular/router';
import { Observable, forkJoin, of } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { EXPORTACAO_SERVICE } from '../../../services/exportacao/exportacao-service.token';
import {
  ExportacaoCompleta,
  IExportacaoService,
  SalvarExportacaoPayload
} from '../../../services/exportacao/exportacao-service.interface';
import { Exportacao, ExportacaoItem, AIAssistantMessage } from '../../../../types/exportacao';
import { ExportDraft } from '../../../../types/ai-hub';
import {
  AiAssistantDialogComponent,
  AiAssistantDialogData
} from '../ai-assistant-dialog/ai-assistant-dialog.component';
import { ImportadorFormDialogComponent } from '../importador-form-dialog/importador-form-dialog.component';
import { IMPORTADOR_SERVICE } from '../../../services/importador/importador-service.token';
import { IImportadorService } from '../../../services/importador/importador-service.interface';
import { Importador } from '../../../../types/importador';
import { ProdutoFormDialogComponent } from '../produto-form-dialog/produto-form-dialog.component';
import { PRODUTO_SERVICE } from '../../../services/produto/produto-service.token';
import { IProdutoService } from '../../../services/produto/produto-service.interface';
import { Produto } from '../../../../types/produto';
import { ReferenciasHttpService } from '../../../services/referencias/referencias-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { LogisticsRegistrosHttpService } from '../../../services/logistics/logistics-registros-http.service';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import {
  AplicacaoIa,
  PreencherComIaComponent,
  ResultadoPreenchimentoIa
} from '../../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import { parseIsoDate, toIsoDate } from '../../../shared/date/date-utils';
import { aplicarErrosCampos, mensagemErro } from '../../../services/http-erro';

// Imports Angular Material
import { CommonModule } from '@angular/common';
import { FormsModule, ReactiveFormsModule } from '@angular/forms';
import { MatStepperModule } from '@angular/material/stepper';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatDialogModule } from '@angular/material/dialog';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatSnackBarModule, MatSnackBar } from '@angular/material/snack-bar';
import { MatDividerModule } from '@angular/material/divider';

/** Campos de tela gravados em export_detalhe (o agregado guarda destino, incoterm, moeda, importador, itens, custo). */
const CAMPOS_DETALHE_BASICO = ['export_type', 'priority', 'is_urgent', 'destination_port', 'origin_port',
  'payment_terms', 'exchange_rate', 'description'] as const;

@Component({
  selector: 'app-exportacao-form',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    ReactiveFormsModule,
    MatStepperModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatDatepickerModule,
    MatButtonModule,
    MatIconModule,
    MatDialogModule,
    MatCardModule,
    MatChipsModule,
    MatAutocompleteModule,
    MatCheckboxModule,
    MatSlideToggleModule,
    MatProgressSpinnerModule,
    MatTableModule,
    MatTooltipModule,
    MatSnackBarModule,
    MatDividerModule,
    RefAutocompleteComponent,
    PreencherComIaComponent,
    InputMaskDirective
  ],
  providers: [...PT_BR_DATE_PROVIDERS],
  templateUrl: './exportacao-form.component.html',
  styleUrls: ['./exportacao-form.component.scss']
})
export class ExportacaoFormComponent implements OnInit {
  @ViewChild('stepper') stepper!: MatStepper;

  private readonly referencias = inject(ReferenciasHttpService);
  private readonly logistica = inject(LogisticsRegistrosHttpService);

  basicInfoForm!: FormGroup;
  productInfoForm!: FormGroup;
  logisticsForm!: FormGroup;
  documentsForm!: FormGroup;
  reviewForm!: FormGroup;

  loading = false;
  saving = false;
  isEditMode = false;
  erroGeral: string | null = null;
  avisoIa: string | null = null;

  // Combos vindos das referências do EIP
  currencies: RefOption[] = [];
  incoterms: RefOption[] = [];
  transportModes: RefOption[] = [];
  paises: RefOption[] = [];
  portosOrigem: RefOption[] = [];
  portosDestino: RefOption[] = [];
  transportadoras: RefOption[] = [];
  navios: RefOption[] = [];
  importadorOptions: RefOption[] = [];
  // Enumerações da tela (não são cadastros do EIP)
  readonly paymentTerms = ['Pagamento antecipado', 'Carta de crédito (L/C)', 'Cobrança documentária (CAD)',
    'Remessa direta 30 dias', 'Remessa direta 60 dias', 'Remessa direta 90 dias', 'Open account'];
  readonly packagingTypes = ['Container 20ft', 'Container 40ft', 'Container 40ft HC', 'Container reefer',
    'Granel', 'Big bag', 'Sacaria', 'Pallet', 'Caixas'];

  importadores: Importador[] = [];
  importadoresLoading = false;
  produtos: Produto[] = [];
  produtosLoading = false;
  produtoFiltro = '';

  exportItems: ExportacaoItem[] = [];

  aiMessages: AIAssistantMessage[] = [];
  /** Origem gravada: MANUAL, IA (rascunho por comando) ou OCR (documento lido). */
  private origem: 'MANUAL' | 'IA' | 'OCR' = 'MANUAL';

  readonly rotulosIa: Record<string, string> = {
    customer_id: 'Importador',
    destination_country: 'País de destino',
    incoterm: 'Incoterm',
    currency: 'Moeda',
    payment_terms: 'Condição de pagamento',
    product_id: 'Produto',
    quantity: 'Quantidade',
    unit_price: 'Preço unitário',
    transport_mode: 'Modal',
    origin_port: 'Porto de embarque',
    destination_port: 'Porto de destino',
    etd: 'ETD',
    eta: 'ETA',
    description: 'Observações',
    items: 'Itens'
  };
  readonly iaDocumento = (file: File): Observable<ResultadoPreenchimentoIa> =>
    this.exportacaoService.preencherPorDocumento(file);
  readonly iaTexto = (texto: string): Observable<ResultadoPreenchimentoIa> =>
    this.exportacaoService.preencherPorTexto(texto);

  isDialog = false;
  exportacaoId?: string;
  private loadedExportacao?: ExportacaoCompleta;

  constructor(
    private formBuilder: FormBuilder,
    @Inject(EXPORTACAO_SERVICE) private exportacaoService: IExportacaoService,
    @Inject(IMPORTADOR_SERVICE) private importadorService: IImportadorService,
    @Inject(PRODUTO_SERVICE) private produtoService: IProdutoService,
    private snackBar: MatSnackBar,
    private router: Router,
    private route: ActivatedRoute,
    private dialog: MatDialog,
    @Optional() public dialogRef?: MatDialogRef<ExportacaoFormComponent>,
    @Optional() @Inject(MAT_DIALOG_DATA) public data?: { exportacao?: Exportacao; mode: 'create' | 'edit' }
  ) {
    this.isDialog = !!dialogRef;
    if (this.isDialog && this.data) {
      this.isEditMode = this.data.mode === 'edit';
      this.exportacaoId = this.data.exportacao?.export_id;
    } else {
      this.exportacaoId = this.route.snapshot.params['id'];
      this.isEditMode = !!this.exportacaoId;
    }
    this.initializeForms();
  }

  ngOnInit(): void {
    this.loadFormData();
    this.carregarImportadores();
    this.carregarProdutos();
    if (this.isEditMode && this.exportacaoId) {
      this.loadExportacaoById(this.exportacaoId);
    } else {
      const draft = (typeof history !== 'undefined' ? history.state?.draft : null) as ExportDraft | null;
      if (draft) {
        this.aplicarRascunho(draft);
      }
    }
  }

  private initializeForms(): void {
    this.basicInfoForm = this.formBuilder.group({
      export_number: [{ value: '', disabled: true }],
      export_type: ['Regular', Validators.required],
      priority: ['Normal', Validators.required],
      is_urgent: [false],
      customer_id: ['', Validators.required],
      destination_country: ['', Validators.required],
      destination_port: [''],
      origin_port: [''],
      payment_terms: ['', Validators.required],
      currency: ['USD', Validators.required],
      exchange_rate: [null, [Validators.min(0.0001)]],
      incoterm: ['FOB', Validators.required],
      estimated_value: [{ value: 0, disabled: true }],
      description: ['']
    });

    this.productInfoForm = this.formBuilder.group({
      total_weight: [{ value: 0, disabled: true }],
      total_volume: [{ value: 0, disabled: true }],
      packaging_type: ['Container 20ft', Validators.required],
      special_handling: [''],
      hazardous_material: [false],
      temperature_controlled: [false],
      min_temperature: [null],
      max_temperature: [null]
    });

    this.logisticsForm = this.formBuilder.group({
      transport_mode: ['MARITIMO', Validators.required],
      carrier_id: [''],
      vessel_id: [''],
      container_number: [''],
      seal_number: [''],
      etd: [null, Validators.required],
      eta: [null],
      route_description: [''],
      pickup_address: [''],
      delivery_address: [''],
      insurance_required: [false],
      insurance_value: [null, [Validators.min(0)]],
      customs_broker: [''],
      freight_forwarder: ['']
    });

    this.documentsForm = this.formBuilder.group({
      commercial_invoice_required: [true],
      packing_list_required: [true],
      bill_of_lading_required: [true],
      certificate_origin_required: [false],
      phytosanitary_required: [false],
      health_certificate_required: [false],
      export_license_required: [false],
      additional_documents: [''],
      special_instructions: ['']
    });

    this.reviewForm = this.formBuilder.group({
      total_cost: [null, [Validators.min(0)]],
      final_review: [false, Validators.requiredTrue]
    });
  }

  private loadFormData(): void {
    const seguro = <T>(o: Observable<T[]>) => o.pipe(catchError(() => of([] as T[])));
    forkJoin({
      moedas: seguro(this.referencias.moedas()),
      incoterms: seguro(this.referencias.incoterms()),
      modais: seguro(this.referencias.modais()),
      paises: seguro(this.referencias.paises()),
      origem: seguro(this.referencias.portos('ORIGEM')),
      destino: seguro(this.referencias.portos('DESTINO')),
      transportadoras: seguro(this.logistica.transportadoras()),
      navios: seguro(this.logistica.navios())
    }).subscribe((r) => {
      this.currencies = r.moedas;
      this.incoterms = r.incoterms;
      this.transportModes = r.modais;
      this.paises = r.paises;
      this.portosOrigem = r.origem;
      this.portosDestino = r.destino;
      this.transportadoras = r.transportadoras.map((t) => ({ value: t.id, nome: t.name }));
      this.navios = r.navios.map((n) => ({ value: n.id, nome: n.name, codigo: n.imo ?? null }));
    });
  }

  private carregarImportadores(): void {
    this.importadoresLoading = true;
    this.importadorService.listar().subscribe({
      next: (importadores) => {
        this.importadores = importadores ?? [];
        this.importadorOptions = this.importadores.map((i) => ({
          value: i.id,
          nome: i.name,
          codigo: i.document ?? null
        }));
        this.importadoresLoading = false;
      },
      error: () => {
        this.showError('Erro ao carregar importadores');
        this.importadoresLoading = false;
      }
    });
  }

  get importadorSelecionado(): Importador | undefined {
    return this.importadores.find((i) => i.id === this.basicInfoForm.get('customer_id')?.value);
  }

  get nomeDestino(): string {
    const v = this.basicInfoForm.get('destination_country')?.value;
    return this.paises.find((p) => p.value === v)?.nome ?? v ?? '';
  }

  get modalSelecionado(): string {
    const v = this.logisticsForm.get('transport_mode')?.value;
    return this.transportModes.find((m) => m.value === v)?.nome ?? v ?? '';
  }

  get documentosExigidos(): number {
    const d = this.documentsForm.value as Record<string, unknown>;
    return Object.keys(d).filter((k) => k.endsWith('_required') && d[k] === true).length;
  }

  iconeModal(codigo: string): string {
    switch (codigo) {
      case 'MARITIMO':
      case 'FLUVIAL':
        return 'directions_boat';
      case 'AEREO':
        return 'flight';
      case 'FERROVIARIO':
        return 'train';
      default:
        return 'local_shipping';
    }
  }

  abrirNovoImportador(): void {
    this.dialog
      .open(ImportadorFormDialogComponent, { width: '520px', maxWidth: '92vw', autoFocus: true })
      .afterClosed()
      .subscribe((created?: Importador) => {
        if (created) {
          this.importadores = [...this.importadores, created];
          this.importadorOptions = [...this.importadorOptions, { value: created.id, nome: created.name, codigo: created.document ?? null }];
          this.basicInfoForm.patchValue({ customer_id: created.id });
        }
      });
  }

  private carregarProdutos(): void {
    this.produtosLoading = true;
    this.produtoService.listar().subscribe({
      next: (produtos) => {
        this.produtos = produtos ?? [];
        this.produtosLoading = false;
      },
      error: () => {
        this.showError('Erro ao carregar produtos');
        this.produtosLoading = false;
      }
    });
  }

  filtrarProdutos(term: string): Produto[] {
    const t = (term ?? '').trim().toLowerCase();
    if (!t) {
      return this.produtos;
    }
    return this.produtos.filter(
      (p) => (p.name ?? '').toLowerCase().includes(t) || (p.ncm ?? '').toLowerCase().includes(t)
    );
  }

  onProdutoSelecionado(item: ExportacaoItem, produtoId: string): void {
    const p = this.produtos.find((prod) => prod.id === produtoId);
    if (!p) {
      return;
    }
    item.product_id = p.id;
    item.product_name = p.name ?? '';
    item.ncm_code = p.ncm ?? '';
    item.product_description = p.description ?? '';
    item.unit = p.unit ?? item.unit;
    if (!item.unit_price) {
      item.unit_price = p.standardPrice ?? 0;
    }
    item.country_of_origin = p.originCountry ?? item.country_of_origin;
    this.updateProductValue(item);
  }

  abrirNovoProduto(item?: ExportacaoItem): void {
    this.dialog
      .open(ProdutoFormDialogComponent, { width: '560px', maxWidth: '92vw', autoFocus: true })
      .afterClosed()
      .subscribe((created?: Produto) => {
        if (created) {
          this.produtos = [...this.produtos, created];
          if (item) {
            this.onProdutoSelecionado(item, created.id);
          }
        }
      });
  }

  private populateFormsWithExportacao(e: ExportacaoCompleta): void {
    this.loadedExportacao = e;
    this.origem = e.origem ?? 'MANUAL';
    const x = e as unknown as Record<string, unknown>;
    this.basicInfoForm.patchValue({
      export_number: e.export_number,
      export_type: x['export_type'] ?? 'Regular',
      priority: x['priority'] ?? 'Normal',
      is_urgent: x['is_urgent'] ?? false,
      customer_id: e.customer_id ?? '',
      destination_country: e.destination_country,
      destination_port: x['destination_port'] ?? '',
      origin_port: x['origin_port'] ?? '',
      payment_terms: x['payment_terms'] ?? '',
      currency: e.currency,
      exchange_rate: x['exchange_rate'] ?? null,
      incoterm: e.incoterm,
      description: x['description'] ?? ''
    });
    this.exportItems = (e.items ?? []).map((i) => ({
      ...i,
      weight: Number((x['item_weights'] as Record<string, number> | undefined)?.[i.product_id] ?? 0),
      volume: Number((x['item_volumes'] as Record<string, number> | undefined)?.[i.product_id] ?? 0)
    }));
    this.updateProductTotals();
    this.productInfoForm.patchValue({
      packaging_type: x['packaging_type'] ?? 'Container 20ft',
      special_handling: x['special_handling'] ?? '',
      hazardous_material: x['hazardous_material'] ?? false,
      temperature_controlled: x['temperature_controlled'] ?? false,
      min_temperature: x['min_temperature'] ?? null,
      max_temperature: x['max_temperature'] ?? null
    });
    this.logisticsForm.patchValue({
      transport_mode: x['transport_mode'] ?? 'MARITIMO',
      carrier_id: x['carrier_id'] ?? '',
      vessel_id: x['vessel_id'] ?? '',
      container_number: x['container_number'] ?? '',
      seal_number: x['seal_number'] ?? '',
      etd: parseIsoDate(String(x['etd_planejado'] ?? e.etd ?? '') || null),
      eta: parseIsoDate(String(x['eta_planejado'] ?? e.eta ?? '') || null),
      route_description: x['route_description'] ?? '',
      pickup_address: x['pickup_address'] ?? '',
      delivery_address: x['delivery_address'] ?? '',
      insurance_required: x['insurance_required'] ?? false,
      insurance_value: x['insurance_value'] ?? null,
      customs_broker: x['customs_broker'] ?? '',
      freight_forwarder: x['freight_forwarder'] ?? ''
    });
    const docs: Record<string, unknown> = {};
    Object.keys(this.documentsForm.controls).forEach((k) => {
      if (x[k] !== undefined) docs[k] = x[k];
    });
    this.documentsForm.patchValue(docs);
    this.reviewForm.patchValue({ total_cost: e.total_cost ?? null });
  }

  /** Rascunho da Criação Inteligente (lista): o usuário revisa antes de gravar. */
  private aplicarRascunho(d: ExportDraft): void {
    this.origem = 'IA';
    const pais = this.paises.find(
      (p) => p.nome.toLowerCase() === (d.destination ?? '').toLowerCase() || p.codigo === d.destination
    );
    this.basicInfoForm.patchValue({
      incoterm: d.incoterm || 'FOB',
      destination_country: pais?.value ?? '',
      description: d.notes ?? ''
    });
    const prod = this.produtos.find(
      (p) => (d.ncm && p.ncm === d.ncm) || (p.name ?? '').toLowerCase() === (d.product ?? '').toLowerCase()
    );
    if (prod) {
      this.addProduct();
      const item = this.exportItems[this.exportItems.length - 1];
      item.quantity = Number(d.quantity) || 0;
      this.onProdutoSelecionado(item, prod.id);
    }
    const porto = this.portosOrigem.find((o) => o.value === d.origin || o.nome.toLowerCase() === (d.origin ?? '').toLowerCase());
    if (porto) this.basicInfoForm.patchValue({ origin_port: porto.value });
    this.avisoIa = 'Rascunho gerado pela IA. Selecione o importador e revise todos os campos antes de criar a exportação.';
  }

  /** Aplica as sugestões aceitas do "Preencher com IA" (texto ou OCR). */
  aplicarIa(a: AplicacaoIa): void {
    this.origem = a.resultado.ocrStatus === 'NAO_EXECUTADO' ? 'IA' : this.origem === 'MANUAL' ? 'IA' : this.origem;
    let produtoId: string | null = null;
    let quantidade: number | null = null;
    let preco: number | null = null;
    for (const s of a.sugestoes) {
      if (!s.value) continue;
      switch (s.field) {
        case 'destination_country': {
          const p = this.paises.find((o) => o.codigo === s.value || o.nome.toLowerCase() === s.value!.toLowerCase());
          if (p) this.basicInfoForm.patchValue({ destination_country: p.value });
          break;
        }
        case 'origin_port':
        case 'destination_port': {
          const lista = s.field === 'origin_port' ? this.portosOrigem : this.portosDestino;
          const v = s.value.toLowerCase();
          const p = lista.find((o) => o.value.toLowerCase() === v || o.nome.toLowerCase().includes(v));
          if (p) this.basicInfoForm.patchValue({ [s.field]: p.value });
          break;
        }
        case 'customer_id':
        case 'incoterm':
        case 'currency':
        case 'payment_terms':
        case 'description':
          this.basicInfoForm.patchValue({ [s.field]: s.value });
          break;
        case 'transport_mode':
          this.logisticsForm.patchValue({ transport_mode: s.value });
          break;
        case 'etd':
        case 'eta':
          this.logisticsForm.patchValue({ [s.field]: parseIsoDate(s.value) });
          break;
        case 'product_id':
          produtoId = s.value;
          break;
        case 'quantity':
          quantidade = Number(s.value);
          break;
        case 'unit_price':
          preco = Number(s.value);
          break;
      }
    }
    if (produtoId && this.produtos.some((p) => p.id === produtoId)) {
      let item = this.exportItems.find((i) => i.product_id === produtoId);
      if (!item) {
        this.addProduct();
        item = this.exportItems[this.exportItems.length - 1];
      }
      if (preco && preco > 0) item.unit_price = preco;
      if (quantidade && quantidade > 0) item.quantity = quantidade;
      this.onProdutoSelecionado(item, produtoId);
    }
    this.avisoIa = 'Campos sugeridos pela IA aplicados. Revise antes de salvar.';
  }

  addProduct(): void {
    this.exportItems.push({
      item_id: crypto.randomUUID(),
      product_id: '',
      product_name: '',
      product_description: '',
      ncm_code: '',
      quantity: 0,
      unit: 'MT',
      unit_price: 0,
      total_value: 0,
      weight: 0,
      volume: 0,
      country_of_origin: 'Brasil'
    });
    this.updateProductTotals();
  }

  removeProduct(index: number): void {
    this.exportItems.splice(index, 1);
    this.updateProductTotals();
  }

  updateProductValue(item: ExportacaoItem): void {
    item.total_value = Math.round((Number(item.quantity) || 0) * (Number(item.unit_price) || 0) * 100) / 100;
    this.updateProductTotals();
  }

  private updateProductTotals(): void {
    this.productInfoForm.patchValue({
      total_weight: this.exportItems.reduce((s, i) => s + (Number(i.weight) || 0), 0),
      total_volume: this.exportItems.reduce((s, i) => s + (Number(i.volume) || 0), 0)
    });
    this.basicInfoForm.patchValue({
      estimated_value: this.exportItems.reduce((s, i) => s + (Number(i.total_value) || 0), 0)
    });
  }

  /** Assistente: Gemini com as exportações reais do Tenant (contexto desta exportação em edição). */
  openAIAssistant(): void {
    const data: AiAssistantDialogData = {
      messages: this.aiMessages,
      onSend: (query: string) => this.exportacaoService.processAIQuery(query, this.exportacaoId)
    };
    this.dialog.open(AiAssistantDialogComponent, {
      data,
      width: '560px',
      maxWidth: '92vw',
      autoFocus: true,
      panelClass: 'ai-assistant-dialog-panel'
    });
  }

  nextStep(): void {
    if (this.stepper.selectedIndex < 4) {
      this.stepper.next();
    }
  }

  previousStep(): void {
    if (this.stepper.selectedIndex > 0) {
      this.stepper.previous();
    }
  }

  isStepValid(stepIndex: number): boolean {
    switch (stepIndex) {
      case 0: return this.basicInfoForm.valid;
      case 1: return this.productInfoForm.valid && this.itensValidos();
      case 2: return this.logisticsForm.valid;
      case 3: return this.documentsForm.valid;
      case 4: return this.reviewForm.valid;
      default: return false;
    }
  }

  private itensValidos(): boolean {
    return this.exportItems.length > 0 &&
      this.exportItems.every((i) => !!i.product_id && Number(i.quantity) > 0 && Number(i.unit_price) > 0);
  }

  onSubmit(): void {
    if (!(this.basicInfoForm.valid && this.productInfoForm.valid && this.logisticsForm.valid &&
        this.documentsForm.valid && this.reviewForm.valid && this.itensValidos())) {
      this.showError('Preencha os campos obrigatórios e selecione produto, quantidade e preço em todos os itens.');
      return;
    }
    this.saving = true;
    this.erroGeral = null;
    const id = this.isEditMode ? (this.loadedExportacao?.export_id ?? this.exportacaoId ?? null) : null;
    this.exportacaoService.salvarCompleta(id, this.buildPayload()).subscribe({
      next: (r) => {
        this.saving = false;
        this.showSuccess(this.isEditMode ? 'Exportação atualizada.' : `Exportação ${r.export_number ?? ''} criada como rascunho.`);
        if (this.isDialog && this.dialogRef) {
          this.dialogRef.close(true);
        } else {
          this.router.navigate(['/home-logged/exportacoes/gerenciar']);
        }
      },
      error: (err) => {
        this.saving = false;
        const msgs = [
          ...aplicarErrosCampos(this.basicInfoForm, err, this.rotulosIa),
          ...aplicarErrosCampos(this.reviewForm, err, this.rotulosIa)
        ];
        this.erroGeral = msgs.length ? [...new Set(msgs)].join(' · ') : mensagemErro(err, 'exportações');
        this.showError(this.erroGeral);
      }
    });
  }

  private buildPayload(): SalvarExportacaoPayload {
    const b = this.basicInfoForm.getRawValue();
    const p = this.productInfoForm.getRawValue();
    const l = this.logisticsForm.getRawValue();
    const d = this.documentsForm.getRawValue();
    const r = this.reviewForm.getRawValue();
    const detalhes: Record<string, unknown> = {};
    for (const k of CAMPOS_DETALHE_BASICO) {
      detalhes[k] = b[k];
    }
    Object.assign(detalhes, {
      packaging_type: p.packaging_type,
      special_handling: p.special_handling,
      hazardous_material: p.hazardous_material,
      temperature_controlled: p.temperature_controlled,
      min_temperature: p.min_temperature,
      max_temperature: p.max_temperature,
      total_weight: p.total_weight,
      total_volume: p.total_volume,
      item_weights: Object.fromEntries(this.exportItems.map((i) => [i.product_id, Number(i.weight) || 0])),
      item_volumes: Object.fromEntries(this.exportItems.map((i) => [i.product_id, Number(i.volume) || 0])),
      transport_mode: l.transport_mode,
      carrier_id: l.carrier_id || null,
      carrier_name: this.transportadoras.find((t) => t.value === l.carrier_id)?.nome ?? null,
      vessel_id: l.vessel_id || null,
      vessel_flight: this.navios.find((n) => n.value === l.vessel_id)?.nome ?? null,
      container_number: l.container_number,
      seal_number: l.seal_number,
      etd_planejado: toIsoDate(l.etd),
      eta_planejado: toIsoDate(l.eta),
      route_description: l.route_description,
      pickup_address: l.pickup_address,
      delivery_address: l.delivery_address,
      insurance_required: l.insurance_required,
      insurance_value: l.insurance_required ? l.insurance_value : null,
      customs_broker: l.customs_broker,
      freight_forwarder: l.freight_forwarder,
      ...d
    });
    return {
      customerId: b.customer_id || null,
      destinationCountry: b.destination_country,
      incoterm: b.incoterm,
      currency: b.currency,
      totalCost: r.total_cost === null || r.total_cost === '' || r.total_cost === undefined ? null : Number(r.total_cost),
      itens: this.exportItems.map((i) => ({
        productId: i.product_id,
        description: i.product_name || i.product_description || '',
        quantity: Number(i.quantity),
        unitPrice: Number(i.unit_price)
      })),
      detalhes,
      origem: this.origem
    };
  }

  private showSuccess(message: string): void {
    this.snackBar.open(message, 'Fechar', { duration: 3000, panelClass: ['success-snackbar'] });
  }

  private showError(message: string): void {
    this.snackBar.open(message, 'Fechar', { duration: 6000, panelClass: ['error-snackbar'] });
  }

  onCancel(): void {
    if (this.isDialog && this.dialogRef) {
      this.dialogRef.close();
    } else {
      this.router.navigate(['/home-logged/exportacoes/gerenciar']);
    }
  }

  private loadExportacaoById(id: string): void {
    this.loading = true;
    this.exportacaoService.getExportacaoById(id).subscribe({
      next: (e) => {
        if (e) {
          this.populateFormsWithExportacao(e);
        } else {
          this.showError('Exportação não encontrada');
        }
        this.loading = false;
      },
      error: (err) => {
        this.showError(mensagemErro(err, 'exportações', 'Exportação não encontrada.'));
        this.loading = false;
      }
    });
  }
}
