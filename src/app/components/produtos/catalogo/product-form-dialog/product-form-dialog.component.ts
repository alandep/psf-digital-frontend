import { Component, DestroyRef, Inject, OnInit, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTabsModule } from '@angular/material/tabs';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatDividerModule } from '@angular/material/divider';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { debounceTime, distinctUntilChanged, filter, switchMap, catchError } from 'rxjs/operators';
import { of } from 'rxjs';

import { CatalogoHttpService, CotacaoMercado, NcmConsulta } from '../../../../services/produtos/catalogo-http.service';
import { ReferenciasHttpService } from '../../../../services/referencias/referencias-http.service';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { InputMaskDirective } from '../../../../shared/directives/input-mask.directive';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import { parseIsoDate, toIsoDate } from '../../../../shared/date/date-utils';
import {
  ProductValidationDialogComponent,
  ProductValidationDialogData
} from '../product-validation-dialog/product-validation-dialog.component';
import { Product } from '../../../../../types/productCatalog';

export interface ProductFormDialogData {
  product: Product | null;
  isViewMode: boolean;
}

/** Unidade de preço → (moeda, toneladas por unidade cotada). Bushel de soja/trigo = 27,2155 kg. */
const PRECO_UNIDADE: Record<string, { moeda: string; tPorUnidade: number }> = {
  USD_MT: { moeda: 'USD', tPorUnidade: 1 },
  USD_TON: { moeda: 'USD', tPorUnidade: 1 },
  BRL_MT: { moeda: 'BRL', tPorUnidade: 1 },
  EUR_MT: { moeda: 'EUR', tPorUnidade: 1 },
  USD_BUSHEL: { moeda: 'USD', tPorUnidade: 0.0272155 }
};

@Component({
  selector: 'app-product-form-dialog',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatDialogModule,
    MatTabsModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    MatIconModule,
    MatButtonModule,
    MatCardModule,
    MatTooltipModule,
    MatDividerModule,
    MatProgressSpinnerModule,
    MatDatepickerModule,
    MatSnackBarModule,
    RefAutocompleteComponent,
    InputMaskDirective
  ],
  providers: [...PT_BR_DATE_PROVIDERS],
  templateUrl: './product-form-dialog.component.html',
  styleUrls: ['./product-form-dialog.component.scss']
})
export class ProductFormDialogComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly productService = inject(CatalogoHttpService);
  private readonly referencias = inject(ReferenciasHttpService);
  private readonly destroyRef = inject(DestroyRef);
  public readonly dialogRef = inject(MatDialogRef<ProductFormDialogComponent>);

  public readonly editingProduct: Product | null;
  public readonly isViewMode: boolean;
  public selectedTabIndex = 0;
  public isSaving = false;
  public processandoIa = false;
  public productForm: FormGroup;

  public paises: RefOption[] = [];
  /** Situação da NCM na nomenclatura oficial (Portal Único Siscomex). */
  public ncmStatus: NcmConsulta | null = null;
  public ncmConsultando = false;
  /** Cotações reais (BRL por unidade da moeda) para a simulação de preço. */
  public cotacoes: CotacaoMercado[] = [];
  public cotacoesErro: string | null = null;

  constructor(@Inject(MAT_DIALOG_DATA) public data: ProductFormDialogData) {
    this.editingProduct = data.product;
    this.isViewMode = data.isViewMode;

    this.productForm = this.fb.group({
      // ABA 1: GERAL
      product_code: ['', [Validators.required, Validators.minLength(3)]],
      name: ['', [Validators.required, Validators.minLength(3)]],
      short_name: [''],
      scientific_name: [''],
      description: [''],
      commodity_type: ['GRAO', [Validators.required]],
      origin_country: ['Brasil', [Validators.required]],
      active: [true],

      // ABA 2: FISCAL
      ncm_code: ['', [Validators.required, Validators.pattern(/^\d{4}\.\d{2}\.\d{2}$/)]],
      ncm_description: [{ value: '', disabled: true }],
      hs_code: [{ value: '', disabled: true }],
      export_tax: [0, [Validators.min(0), Validators.max(100)]],
      cfop: ['', [Validators.pattern(/^\d{4}$/)]],
      cest: ['', [Validators.pattern(/^\d{2}\.?\d{3}\.?\d{2}$/)]],
      requires_export_license: [false],
      export_license_type: [''],

      // ABA 3: LOGÍSTICA
      unit: ['MT', [Validators.required]],
      net_weight: [0, [Validators.min(0)]],
      gross_weight: [0, [Validators.min(0)]],
      volume: [0, [Validators.min(0)]],
      package_type: ['BULK'],
      storage_type: ['DRY'],
      density: [{ value: 0, disabled: true }],
      tare_percentage: [{ value: 0, disabled: true }],
      stowage_factor: [0, [Validators.min(0)]],

      // ABA 4: COMERCIAL
      standard_price: [0, [Validators.min(0)]],
      currency: ['USD'],
      price_unit: ['USD_MT'],
      min_order_quantity: [0, [Validators.min(0)]],
      max_order_quantity: [0, [Validators.min(0)]],
      futures_exchange: [''],

      // ABA 5: QUALIDADE
      moisture_content: [0, [Validators.min(0), Validators.max(100)]],
      protein_content: [0, [Validators.min(0), Validators.max(100)]],
      oil_content: [0, [Validators.min(0), Validators.max(100)]],
      foreign_matter: [0, [Validators.min(0), Validators.max(100)]],
      broken_grains: [0, [Validators.min(0), Validators.max(100)]],
      inspection_standard: [''],
      quality_certification: [''],
      analysis_expiry_date: [null as Date | null],

      // ABA 6: IA
      ai_auto_update: [false],
      ai_auto_classify: [false],
      ai_price_prediction: [false],
      ai_confidence_level: [{ value: 'MEDIUM', disabled: true }]
    });
  }

  ngOnInit(): void {
    this.referencias.paises().subscribe({ next: (p) => (this.paises = p), error: () => (this.paises = []) });
    this.carregarCotacoes();
    if (this.editingProduct) {
      this.populateForm(this.editingProduct);
    }
    this.observarNcm();
    this.observarPesos();
    const ncm = this.productForm.get('ncm_code')?.value as string;
    if (ncm && /^\d{4}\.\d{2}\.\d{2}$/.test(ncm)) {
      this.consultarNcm(ncm);
    }
    if (this.isViewMode) {
      this.productForm.disable();
    }
  }

  public get headerTitle(): string {
    if (!this.editingProduct?.product_id) {
      return 'Novo Produto';
    }
    return this.isViewMode ? 'Visualizar Produto' : 'Editar Produto';
  }

  /** Sugestões salvas pelo "Enriquecer com IA" (backend), exibidas na aba IA. */
  public get sugestoesIa(): Record<string, unknown> | null {
    const s = (this.editingProduct?.ai_config as unknown as { ai_suggestions?: Record<string, unknown> } | undefined)
      ?.ai_suggestions;
    return s ?? null;
  }

  public get mercadoIa(): { export_opportunities?: string[]; risk_factors?: string[]; destinos_ja_exportados?: string[] } | null {
    return (this.sugestoesIa?.['market_analysis'] as { export_opportunities?: string[] }) ?? null;
  }

  private observarNcm(): void {
    this.productForm
      .get('ncm_code')!
      .valueChanges.pipe(
        debounceTime(400),
        distinctUntilChanged(),
        filter((v: string) => {
          const ok = /^\d{4}\.\d{2}\.\d{2}$/.test(v ?? '');
          if (!ok) {
            this.ncmStatus = null;
          }
          return ok;
        }),
        takeUntilDestroyed(this.destroyRef)
      )
      .subscribe((v: string) => this.consultarNcm(v));
  }

  private consultarNcm(v: string): void {
    this.ncmConsultando = true;
    this.productService
      .consultarNcm(v)
      .pipe(catchError(() => of(null)))
      .subscribe((r) => {
        this.ncmConsultando = false;
        this.ncmStatus = r;
        if (r?.valido) {
          this.productForm.patchValue({ ncm_description: r.descricao ?? '', hs_code: r.hs ?? '' }, { emitEvent: false });
        } else if (r) {
          this.productForm.patchValue({ ncm_description: '', hs_code: (r.codigo ?? v).replace(/\D/g, '').slice(0, 6) }, { emitEvent: false });
        }
      });
  }

  /** Densidade (kg/m³) e tara (%) calculadas dos pesos e do volume informados. */
  private observarPesos(): void {
    const recalcular = () => {
      const v = this.productForm.getRawValue();
      const net = Number(v.net_weight) || 0;
      const gross = Number(v.gross_weight) || 0;
      const vol = Number(v.volume) || 0;
      this.productForm.patchValue(
        {
          density: net && vol ? Math.round((net / vol) * 100) / 100 : 0,
          tare_percentage: gross > 0 && gross >= net ? Math.round(((gross - net) / gross) * 10000) / 100 : 0
        },
        { emitEvent: false }
      );
    };
    ['net_weight', 'gross_weight', 'volume'].forEach((c) =>
      this.productForm.get(c)!.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(recalcular)
    );
    recalcular();
  }

  private carregarCotacoes(): void {
    this.productService.cotacoes(['USD', 'EUR', 'CNY']).subscribe({
      next: (c) => {
        this.cotacoes = c ?? [];
        this.cotacoesErro = null;
      },
      error: (e: Error) => (this.cotacoesErro = e.message)
    });
  }

  private taxaBrl(moeda: string): number | null {
    if (moeda === 'BRL') return 1;
    const c = this.cotacoes.find((x) => x.currency === moeda);
    return c?.rate ? Number(c.rate) : null;
  }

  /** Simulação com câmbio real: preço por tonelada em BRL, USD e EUR. */
  public get simulacao(): { moeda: string; valor: number }[] {
    const v = this.productForm.getRawValue();
    const preco = Number(v.standard_price) || 0;
    const pu = PRECO_UNIDADE[v.price_unit] ?? { moeda: v.currency || 'USD', tPorUnidade: 1 };
    const brlOrigem = this.taxaBrl(pu.moeda);
    if (!preco || brlOrigem === null) return [];
    const brlPorT = (preco * brlOrigem) / pu.tPorUnidade;
    return ['BRL', 'USD', 'EUR']
      .map((m) => {
        const t = this.taxaBrl(m);
        return t ? { moeda: m, valor: Math.round((brlPorT / t) * 100) / 100 } : null;
      })
      .filter((x): x is { moeda: string; valor: number } => x !== null);
  }

  private populateForm(product: Product): void {
    const p = product as unknown as Record<string, unknown>;
    const quality = (product.quality_specs ?? {}) as unknown as Record<string, unknown>;
    const ai = (product.ai_config ?? {}) as unknown as Record<string, unknown>;
    const n = (...vals: unknown[]) => {
      for (const x of vals) if (x !== undefined && x !== null && x !== '') return x;
      return null;
    };
    this.productForm.reset();
    this.productForm.patchValue({
      product_code: product.product_code ?? '',
      name: product.name ?? '',
      short_name: product.short_name ?? '',
      scientific_name: product.scientific_name ?? '',
      description: product.description ?? '',
      commodity_type: product.commodity_type ?? 'GRAO',
      origin_country: product.origin_country ?? 'Brasil',
      active: product.active ?? true,
      ncm_code: product.ncm_code ?? '',
      ncm_description: product.ncm_description ?? '',
      hs_code: product.hs_code ?? '',
      export_tax: product.export_tax ?? 0,
      cfop: product.cfop ?? '',
      cest: product.cest ?? '',
      requires_export_license: product.requires_export_license ?? false,
      export_license_type: product.export_license_type ?? '',
      unit: product.unit ?? 'MT',
      net_weight: product.net_weight ?? 0,
      gross_weight: product.gross_weight ?? 0,
      volume: n(product.volume_m3, p['volume']) ?? 0,
      package_type: product.package_type ?? 'BULK',
      storage_type: product.storage_type ?? 'DRY',
      stowage_factor: n(p['stowage_factor']) ?? 0,
      standard_price: product.standard_price ?? 0,
      currency: product.currency ?? 'USD',
      price_unit: product.price_unit ?? 'USD_MT',
      min_order_quantity: n(product.minimum_quantity, p['min_order_quantity']) ?? 0,
      max_order_quantity: n(product.maximum_quantity, p['max_order_quantity']) ?? 0,
      futures_exchange: product.futures_exchange ?? '',
      moisture_content: n(quality['moisture_max'], p['moisture_content']) ?? 0,
      protein_content: n(quality['protein_min'], p['protein_content']) ?? 0,
      oil_content: n(quality['oil_content_min'], p['oil_content']) ?? 0,
      foreign_matter: n(quality['foreign_material_max'], p['foreign_matter']) ?? 0,
      broken_grains: n(quality['broken_kernels_max'], p['broken_grains']) ?? 0,
      inspection_standard: n(quality['inspection_standard'], p['inspection_standard']) ?? '',
      quality_certification: n(p['quality_certification']) ?? '',
      analysis_expiry_date: parseIsoDate((p['analysis_expiry_date'] as string) ?? null),
      ai_auto_update: ai['ai_auto_update_enabled'] ?? false,
      ai_auto_classify: ai['ai_auto_classify'] ?? false,
      ai_price_prediction: ai['ai_price_prediction'] ?? false,
      ai_confidence_level: ai['ai_confidence_level'] ?? 'MEDIUM'
    });
  }

  public close(): void {
    this.dialogRef.close();
  }

  /** Documento Product no formato do backend (specs de qualidade aninhadas, usadas pelo score dos lotes). */
  private montarProduto(status?: string): Record<string, unknown> {
    const f = this.productForm.getRawValue();
    const ai = (this.editingProduct?.ai_config ?? {}) as unknown as Record<string, unknown>;
    const out: Record<string, unknown> = {
      product_code: f.product_code,
      name: f.name,
      short_name: f.short_name,
      scientific_name: f.scientific_name,
      description: f.description,
      commodity_type: f.commodity_type,
      origin_country: f.origin_country,
      active: f.active,
      status: status ?? (f.active ? 'ACTIVE' : 'INACTIVE'),
      ncm_code: f.ncm_code,
      ncm_description: f.ncm_description,
      hs_code: f.hs_code,
      export_tax: Number(f.export_tax) || 0,
      cfop: f.cfop,
      cest: f.cest,
      requires_export_license: f.requires_export_license,
      export_license_type: f.requires_export_license ? f.export_license_type : null,
      unit: f.unit,
      net_weight: Number(f.net_weight) || 0,
      gross_weight: Number(f.gross_weight) || 0,
      volume_m3: Number(f.volume) || 0,
      density: f.density,
      tare_percentage: f.tare_percentage,
      stowage_factor: Number(f.stowage_factor) || 0,
      package_type: f.package_type,
      storage_type: f.storage_type,
      standard_price: Number(f.standard_price) || 0,
      currency: f.currency,
      price_unit: f.price_unit,
      minimum_quantity: Number(f.min_order_quantity) || 0,
      maximum_quantity: Number(f.max_order_quantity) || 0,
      futures_exchange: f.futures_exchange || null,
      quality_certification: f.quality_certification,
      analysis_expiry_date: toIsoDate(f.analysis_expiry_date),
      quality_specs: {
        moisture_max: Number(f.moisture_content) || null,
        protein_min: Number(f.protein_content) || null,
        oil_content_min: Number(f.oil_content) || null,
        foreign_material_max: Number(f.foreign_matter) || null,
        broken_kernels_max: Number(f.broken_grains) || null,
        inspection_standard: f.inspection_standard || null
      },
      ai_config: {
        ...ai,
        ai_auto_update_enabled: f.ai_auto_update,
        ai_auto_classify: f.ai_auto_classify,
        ai_price_prediction: f.ai_price_prediction
      }
    };
    if (this.editingProduct?.version !== undefined) {
      out['version'] = this.editingProduct.version;
    }
    return out;
  }

  public saveProduct(): void {
    if (this.productForm.invalid) {
      this.productForm.markAllAsTouched();
      this.snackBar.open('Preencha os campos obrigatórios (código, nome, NCM no formato 0000.00.00).', 'Fechar', { duration: 4000 });
      return;
    }
    if (this.ncmStatus && this.ncmStatus.disponivel && !this.ncmStatus.valido) {
      this.snackBar.open('A NCM não existe na nomenclatura oficial vigente.', 'Fechar', { duration: 4000 });
      this.selectedTabIndex = 1;
      return;
    }
    this.isSaving = true;
    // O componente pai persiste (create/update), trata erros 422 e recarrega a lista.
    this.dialogRef.close(this.montarProduto());
  }

  /** Salva como pendente de revisão (status PENDING). */
  public saveAsDraft(): void {
    if (!this.productForm.get('product_code')?.valid || !this.productForm.get('name')?.valid) {
      this.snackBar.open('Informe ao menos código e nome para salvar como pendente.', 'Fechar', { duration: 4000 });
      return;
    }
    this.dialogRef.close(this.montarProduto('PENDING'));
  }

  /** Gemini sugere descrição, specs e mercados (backend); as sugestões aparecem na aba IA. */
  public enrichProductWithAI(): void {
    const id = this.editingProduct?.product_id;
    if (!id) {
      this.snackBar.open('Salve o produto primeiro ou use "Criar com IA" na lista.', 'Fechar', { duration: 4000 });
      return;
    }
    this.processandoIa = true;
    this.productService.enrichProductWithAI(id).subscribe({
      next: (p) => {
        this.processandoIa = false;
        (this.editingProduct as Product).ai_config = p.ai_config;
        const ok = p.ai_config?.ai_enrichment_status === 'COMPLETED';
        this.snackBar.open(ok ? 'Sugestões da IA disponíveis na aba IA.' : 'A IA não conseguiu gerar sugestões agora.', 'Fechar', {
          duration: 4000
        });
      },
      error: (e: Error) => {
        this.processandoIa = false;
        this.snackBar.open(e.message, 'Fechar', { duration: 4000 });
      }
    });
  }

  /** Aplica a sugestão de descrição/specs da IA (o usuário ainda precisa salvar). */
  public aplicarSugestoesIa(): void {
    const s = this.sugestoesIa;
    if (!s) return;
    const specs = (s['suggested_specs'] ?? {}) as Record<string, number>;
    this.productForm.patchValue({
      description: this.productForm.get('description')?.value || (s['suggested_description'] as string) || '',
      moisture_content: this.productForm.get('moisture_content')?.value || specs['moisture_max'] || 0,
      protein_content: this.productForm.get('protein_content')?.value || specs['protein_min'] || 0,
      foreign_matter: this.productForm.get('foreign_matter')?.value || specs['foreign_material_max'] || 0
    });
    this.snackBar.open('Sugestões aplicadas nos campos vazios. Revise e salve.', 'Fechar', { duration: 4000 });
  }

  /** Validação real no backend: regras do catálogo + NCM na nomenclatura oficial. */
  public validateCurrentProduct(): void {
    const produto = this.montarProduto() as unknown as Product;
    this.productService.validateProduct(produto).subscribe({
      next: (result) => {
        const data: ProductValidationDialogData = {
          productName: (produto.name as string) || 'Produto',
          isValid: result.isValid,
          errors: (result.errors ?? []).map((e) => ({ field: e.field, message: e.message, severity: e.severity })),
          warnings: (result.warnings ?? []).map((w) => ({ field: w.field, message: w.message, suggestion: w.suggestion }))
        };
        this.dialog.open(ProductValidationDialogComponent, {
          width: '560px',
          maxWidth: '92vw',
          autoFocus: false,
          panelClass: 'product-validation-dialog-panel',
          data
        });
      },
      error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 4000 })
    });
  }
}
