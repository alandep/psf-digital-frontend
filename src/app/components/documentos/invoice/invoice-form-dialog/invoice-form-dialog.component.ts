import { ChangeDetectorRef, Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormArray, FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { forkJoin, of, catchError, map, OperatorFunction, switchMap } from 'rxjs';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';

import { INVOICES_SERVICE } from '../../../../services/invoices/invoices-service.token';
import { INTEGRACOES_SERVICE } from '../../../../services/integracoes/integracoes-service.token';
import { ReferenciasHttpService } from '../../../../services/referencias/referencias-http.service';
import { ProdutoHttpService } from '../../../../services/produto/produto-http.service';
import { ImportadorHttpService } from '../../../../services/importador/importador-http.service';
import { EXPORTACAO_SERVICE } from '../../../../services/exportacao/exportacao-service.token';
import { DUE_SERVICE } from '../../../../services/due/due-service.token';
import { apiErrorMessage } from '../../../../services/finance/finance-utils';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { InputMaskDirective } from '../../../../shared/directives/input-mask.directive';
import { cnpjValidator } from '../../../../shared/validators/br-document.validators';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import {
  Invoice, InvoiceOption, InvoiceOptions, InvoiceProduct, InvoiceWriteRequest
} from '../../../../../types/invoice';
import { isoDate, parseIso } from '../invoice-utils';

export interface InvoiceFormDialogData {
  invoice: Invoice;
  options: InvoiceOptions | null;
}

interface ProdutoInfo { name: string; ncm: string; description: string; }

@Component({
  selector: 'app-invoice-form-dialog',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatIconModule, MatFormFieldModule,
    MatInputModule, MatSelectModule, MatDatepickerModule, MatProgressBarModule, MatTooltipModule,
    RefAutocompleteComponent, InputMaskDirective
  ],
  providers: PT_BR_DATE_PROVIDERS,
  template: `
    <h2 mat-dialog-title>Editar Invoice {{ inv.invoiceNumber }}</h2>
    <mat-progress-bar *ngIf="loading || saving" mode="indeterminate"></mat-progress-bar>
    <mat-dialog-content class="form-body">
      <div class="error-banner" *ngIf="error">
        <mat-icon>error_outline</mat-icon>
        <span>{{ error }}</span>
        <button mat-button type="button" *ngIf="conflict" (click)="reload()">Recarregar</button>
      </div>

      <form [formGroup]="form" (ngSubmit)="save()">
        <h3 class="group-title">Partes</h3>
        <div class="grid">
          <mat-form-field appearance="outline">
            <mat-label>Nº da Invoice</mat-label>
            <input matInput formControlName="invoiceNumber" maxlength="60">
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Exportador</mat-label>
            <input matInput formControlName="exporterName" maxlength="200">
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>CNPJ do Exportador</mat-label>
            <input matInput formControlName="exporterCnpj" appMask="cnpj" placeholder="00.000.000/0000-00">
            <mat-error>CNPJ inválido</mat-error>
          </mat-form-field>
          <app-ref-autocomplete label="Comprador" formControlName="buyerId" [options]="compradores"
                                [loading]="loading" placeholder="Buscar comprador..."></app-ref-autocomplete>
          <app-ref-autocomplete label="País do comprador" formControlName="buyerCountry" [options]="paises"
                                [loading]="loading" placeholder="Buscar país..."></app-ref-autocomplete>
          <mat-form-field appearance="outline">
            <mat-label>Endereço do comprador</mat-label>
            <input matInput formControlName="buyerAddress" maxlength="300">
          </mat-form-field>
        </div>

        <h3 class="group-title">Logística</h3>
        <div class="grid">
          <app-ref-autocomplete label="Porto de origem" formControlName="portOrigin" [options]="portos"
                                [loading]="loading" placeholder="Buscar porto..."></app-ref-autocomplete>
          <app-ref-autocomplete label="Porto de destino" formControlName="portDestination" [options]="portos"
                                [loading]="loading" placeholder="Buscar porto..."></app-ref-autocomplete>
          <mat-form-field appearance="outline">
            <mat-label>Incoterm</mat-label>
            <mat-select formControlName="incoterm">
              <mat-option [value]="''">Não informado</mat-option>
              <mat-option *ngFor="let o of incoterms" [value]="o.value">{{ o.nome }}</mat-option>
            </mat-select>
          </mat-form-field>
        </div>

        <h3 class="group-title">Condições comerciais</h3>
        <div class="grid">
          <mat-form-field appearance="outline">
            <mat-label>Forma de pagamento</mat-label>
            <mat-select formControlName="paymentMethod">
              <mat-option [value]="''">Não informado</mat-option>
              <mat-option *ngFor="let o of formasPagamento" [value]="o.value">{{ o.label }}</mat-option>
            </mat-select>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Condição de venda</mat-label>
            <mat-select formControlName="saleCondition">
              <mat-option [value]="''">Não informado</mat-option>
              <mat-option *ngFor="let o of condicoesVenda" [value]="o.value">{{ o.label }}</mat-option>
            </mat-select>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Data de emissão</mat-label>
            <input matInput [matDatepicker]="issuePicker" formControlName="issueDate" placeholder="dd/mm/aaaa"
                   (click)="issuePicker.open()">
            <mat-datepicker-toggle matIconSuffix [for]="issuePicker"></mat-datepicker-toggle>
            <mat-datepicker #issuePicker></mat-datepicker>
            <mat-error>Data inválida</mat-error>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Nº do contrato</mat-label>
            <input matInput formControlName="contractNumber" maxlength="60">
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Packing List (nº)</mat-label>
            <input matInput formControlName="packingListNumber" maxlength="60">
          </mat-form-field>
        </div>

        <h3 class="group-title">Câmbio</h3>
        <div class="grid">
          <mat-form-field appearance="outline">
            <mat-label>Moeda</mat-label>
            <mat-select formControlName="currency">
              <mat-option [value]="''">Não informada</mat-option>
              <mat-option *ngFor="let o of moedas" [value]="o.value">{{ o.nome }} ({{ o.value }})</mat-option>
            </mat-select>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Taxa de câmbio</mat-label>
            <input matInput type="number" min="0" step="0.000001" formControlName="exchangeRate">
            <mat-error>Valor inválido</mat-error>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Data da taxa</mat-label>
            <input matInput [matDatepicker]="ratePicker" formControlName="exchangeRateDate" placeholder="dd/mm/aaaa"
                   (click)="ratePicker.open()">
            <mat-datepicker-toggle matIconSuffix [for]="ratePicker"></mat-datepicker-toggle>
            <mat-datepicker #ratePicker></mat-datepicker>
          </mat-form-field>
          <div class="ptax-row">
            <button mat-stroked-button type="button" (click)="buscarPtax()" [disabled]="ptaxLoading || !podeBuscarPtax"
                    matTooltip="Informe uma moeda diferente de BRL">
              <mat-icon>currency_exchange</mat-icon> Buscar PTAX
            </button>
            <span class="hint" *ngIf="form.value.exchangeRateSource">
              Fonte: {{ form.value.exchangeRateSource === 'BCB_PTAX' ? 'BCB PTAX (venda)' : 'Manual' }}
            </span>
            <span class="field-error" *ngIf="ptaxError">{{ ptaxError }}</span>
          </div>
        </div>

        <h3 class="group-title">Vínculos</h3>
        <div class="grid">
          <app-ref-autocomplete label="Exportação" formControlName="exportId" [options]="exportacoes"
                                [loading]="loading" placeholder="Buscar exportação..."></app-ref-autocomplete>
          <app-ref-autocomplete label="DU-E" formControlName="dueId" [options]="dues"
                                [loading]="loading" placeholder="Buscar DU-E..."></app-ref-autocomplete>
        </div>

        <h3 class="group-title">Custos</h3>
        <div class="grid">
          <mat-form-field appearance="outline">
            <mat-label>Frete</mat-label>
            <input matInput type="number" min="0" step="0.01" formControlName="freight">
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Seguro</mat-label>
            <input matInput type="number" min="0" step="0.01" formControlName="insurance">
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Outras despesas</mat-label>
            <input matInput type="number" min="0" step="0.01" formControlName="otherExpenses">
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Desconto</mat-label>
            <input matInput type="number" min="0" step="0.01" formControlName="discount">
          </mat-form-field>
        </div>

        <h3 class="group-title">Itens</h3>
        <div class="items" formArrayName="items">
          <div class="items-head">
            <span>Produto</span><span>Descrição comercial</span><span>NCM</span><span>Qtd.</span><span>Unidade</span>
            <span>Peso líq. (kg)</span><span>Peso bruto (kg)</span><span>Preço unit.</span><span>Total</span>
            <span>País de origem</span><span></span>
          </div>
          <div class="item-row" *ngFor="let row of items.controls; let i = index" [formGroupName]="i">
            <app-ref-autocomplete label="Produto" formControlName="productId" [options]="produtos"
                                  [loading]="loading" placeholder="Buscar..."></app-ref-autocomplete>
            <mat-form-field appearance="outline">
              <mat-label>Descrição</mat-label>
              <input matInput formControlName="commercialDescription" maxlength="500">
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>NCM</mat-label>
              <input matInput formControlName="ncm" readonly>
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Qtd.</mat-label>
              <input matInput type="number" min="0" step="any" formControlName="quantity">
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Unidade</mat-label>
              <mat-select formControlName="unit">
                <mat-option [value]="''">-</mat-option>
                <mat-option *ngFor="let u of unidades" [value]="u.value">{{ u.nome }} ({{ u.value }})</mat-option>
              </mat-select>
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Líquido</mat-label>
              <input matInput type="number" min="0" step="any" formControlName="netWeightKg">
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Bruto</mat-label>
              <input matInput type="number" min="0" step="any" formControlName="grossWeightKg">
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Preço</mat-label>
              <input matInput type="number" min="0" step="any" formControlName="unitPrice">
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Total</mat-label>
              <input matInput [value]="lineTotal(i) | number:'1.2-2'" readonly>
            </mat-form-field>
            <app-ref-autocomplete label="Origem" formControlName="countryOrigin" [options]="paises"
                                  [loading]="loading" placeholder="País..."></app-ref-autocomplete>
            <button mat-icon-button type="button" (click)="removeItem(i)" matTooltip="Remover item">
              <mat-icon>delete</mat-icon>
            </button>
          </div>
          <button mat-stroked-button type="button" (click)="addItem()"><mat-icon>add</mat-icon> Adicionar item</button>
        </div>

        <div class="totals">
          <div><span>Subtotal</span><strong>{{ subtotal | number:'1.2-2' }}</strong></div>
          <div><span>Total</span><strong>{{ total | number:'1.2-2' }} {{ form.value.currency }}</strong></div>
          <div><span>Qtd. total</span><strong>{{ totalQty | number:'1.0-4' }}</strong></div>
          <div><span>Peso líquido</span><strong>{{ totalNet | number:'1.0-3' }} kg</strong></div>
          <div><span>Peso bruto</span><strong>{{ totalGross | number:'1.0-3' }} kg</strong></div>
        </div>
        <div class="hint">Os totais são recalculados e confirmados pelo servidor ao salvar.</div>
      </form>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" (click)="dialogRef.close()" [disabled]="saving">Cancelar</button>
      <button mat-raised-button color="primary" type="button" (click)="save()"
              [disabled]="saving || loading || form.invalid">
        <mat-icon>save</mat-icon> Salvar
      </button>
    </mat-dialog-actions>
  `,
  styles: [`
    .form-body { min-width: min(1000px, 90vw); padding-top: 8px; }
    .group-title { margin: 8px 0 4px; font-size: 14px; font-weight: 600; color: #1565c0; }
    .grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 0 16px; }
    mat-form-field { width: 100%; }
    .ptax-row { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; padding-bottom: 20px; }
    .hint { color: #757575; font-size: 12px; }
    .error-banner { display: flex; align-items: center; gap: 8px; padding: 8px 12px; margin-bottom: 8px;
      background: #fdecea; color: #b71c1c; border-radius: 4px; }
    .field-error { color: #b71c1c; font-size: 12px; }
    .items { overflow-x: auto; }
    .items-head, .item-row { display: grid; min-width: 1100px; gap: 0 8px; align-items: start;
      grid-template-columns: 1.4fr 1.4fr 0.9fr 0.7fr 1fr 0.8fr 0.8fr 0.8fr 0.9fr 1.2fr 40px; }
    .items-head { font-size: 12px; color: #616161; font-weight: 600; padding-bottom: 4px; }
    .totals { display: flex; gap: 24px; flex-wrap: wrap; margin: 12px 0 4px; padding: 8px 12px; background: #f5f9ff; border-radius: 6px; }
    .totals div { display: flex; flex-direction: column; }
    .totals span { font-size: 12px; color: #616161; }
    @media (max-width: 1000px) { .grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
    @media (max-width: 640px) { .grid { grid-template-columns: 1fr; } }
  `]
})
export class InvoiceFormDialogComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly svc = inject(INVOICES_SERVICE);
  private readonly integracoes = inject(INTEGRACOES_SERVICE);
  private readonly refs = inject(ReferenciasHttpService);
  private readonly produtoSvc = inject(ProdutoHttpService);
  private readonly importadorSvc = inject(ImportadorHttpService);
  private readonly exportacaoSvc = inject(EXPORTACAO_SERVICE);
  private readonly dueSvc = inject(DUE_SERVICE);
  readonly dialogRef = inject(MatDialogRef<InvoiceFormDialogComponent, Invoice>);
  private readonly data = inject<InvoiceFormDialogData>(MAT_DIALOG_DATA);

  inv: Invoice = this.data.invoice;
  formasPagamento: InvoiceOption[] = this.data.options?.formasPagamento ?? [];
  condicoesVenda: InvoiceOption[] = this.data.options?.condicoesVenda ?? [];

  produtos: RefOption[] = [];
  paises: RefOption[] = [];
  portos: RefOption[] = [];
  compradores: RefOption[] = [];
  exportacoes: RefOption[] = [];
  dues: RefOption[] = [];
  incoterms: RefOption[] = [];
  moedas: RefOption[] = [];
  unidades: RefOption[] = [];
  private produtoInfo = new Map<string, ProdutoInfo>();
  private enderecoComprador = new Map<string, string>();

  loading = true;
  saving = false;
  ptaxLoading = false;
  error = '';
  ptaxError = '';
  conflict = false;

  form = this.fb.group({
    invoiceNumber: [''],
    exporterName: [''],
    exporterCnpj: ['', [cnpjValidator()]],
    buyerId: [''],
    buyerCountry: [''],
    buyerAddress: [''],
    portOrigin: [''],
    portDestination: [''],
    incoterm: [''],
    paymentMethod: [''],
    saleCondition: [''],
    issueDate: [null as Date | null],
    contractNumber: [''],
    packingListNumber: [''],
    currency: [''],
    exchangeRate: [null as number | null, [Validators.min(0)]],
    exchangeRateDate: [null as Date | null],
    exchangeRateSource: ['' as '' | 'BCB_PTAX' | 'MANUAL'],
    exportId: [''],
    dueId: [''],
    freight: [0, [Validators.min(0)]],
    insurance: [0, [Validators.min(0)]],
    otherExpenses: [0, [Validators.min(0)]],
    discount: [0, [Validators.min(0)]],
    items: this.fb.array([] as ReturnType<InvoiceFormDialogComponent['newItem']>[])
  });

  get items(): FormArray<ReturnType<InvoiceFormDialogComponent['newItem']>> {
    return this.form.controls.items as FormArray<ReturnType<InvoiceFormDialogComponent['newItem']>>;
  }

  get podeBuscarPtax(): boolean {
    const c = this.form.value.currency;
    return !!c && c !== 'BRL';
  }

  newItem(p?: Partial<InvoiceProduct>) {
    const g = this.fb.group({
      id: [p?.id ?? ''],
      productId: [p?.productId ?? ''],
      productName: [p?.productName ?? ''],
      commercialDescription: [p?.commercialDescription ?? ''],
      technicalDescription: [p?.technicalDescription ?? ''],
      ncm: [p?.ncm ?? ''],
      quantity: [p?.quantity ?? 0, [Validators.min(0)]],
      unit: [p?.unit ?? ''],
      netWeightKg: [p?.netWeightKg ?? 0, [Validators.min(0)]],
      grossWeightKg: [p?.grossWeightKg ?? 0, [Validators.min(0)]],
      unitPrice: [p?.unitPrice ?? 0, [Validators.min(0)]],
      countryOrigin: [p?.countryOrigin ?? 'BR'],
      lot: [p?.lot ?? '']
    });
    g.controls.productId.valueChanges.subscribe((id) => {
      const info = id ? this.produtoInfo.get(id) : undefined;
      if (info) {
        g.patchValue({ productName: info.name, ncm: info.ncm, commercialDescription: info.description });
      }
    });
    return g;
  }

  ngOnInit(): void {
    this.patch(this.inv);
    const safe = (label: string): OperatorFunction<any, any[]> => catchError((err) => {
      this.error = apiErrorMessage(err, `Não foi possível carregar ${label}.`);
      return of([] as any[]);
    });
    forkJoin({
      produtos: this.produtoSvc.listar().pipe(safe('os produtos')),
      paises: this.refs.paises().pipe(safe('os países')),
      portos: this.refs.portos().pipe(safe('os portos')),
      compradores: this.importadorSvc.listar().pipe(safe('os compradores')),
      exportacoes: this.exportacaoSvc.getExportacoes().pipe(safe('as exportações')),
      dues: this.dueSvc.listar().pipe(safe('as DU-E')),
      incoterms: this.refs.incoterms().pipe(safe('os incoterms')),
      moedas: this.refs.moedas().pipe(safe('as moedas')),
      unidades: this.refs.unidades().pipe(safe('as unidades')),
      itens: this.svc.itens(this.inv.id).pipe(safe('os itens')),
      opcoes: this.data.options ? of([this.data.options]) : this.svc.opcoes().pipe(map((o) => [o]), safe('as opções'))
    }).subscribe((r: any) => {
      this.produtoInfo = new Map(r.produtos.map((p: any) => [p.id, {
        name: p.name ?? '', ncm: p.ncm ?? '', description: p.description ?? p.name ?? ''
      }]));
      this.produtos = r.produtos.filter((p: any) => !!p.name).map((p: any) => ({ value: p.id, nome: p.name, codigo: p.ncm }));
      this.paises = r.paises.filter((p: RefOption) => !!p.codigo)
        .map((p: RefOption) => ({ value: p.codigo as string, nome: p.nome, codigo: p.codigo }));
      this.portos = r.portos.map((p: RefOption) => ({ value: p.nome, nome: p.nome, codigo: p.codigo }));
      this.compradores = r.compradores.filter((i: any) => !!i.name)
        .map((i: any) => ({ value: i.id, nome: i.name, codigo: i.document ?? null }));
      for (const i of r.compradores) {
        const a = i.address ?? i.endereco;
        if (i.id && typeof a === 'string' && a.trim()) this.enderecoComprador.set(i.id, a.trim());
      }
      this.exportacoes = r.exportacoes.map((e: any) => ({
        value: e.export_id, nome: e.export_number || e.export_id, codigo: e.importer_name || null
      }));
      this.dues = r.dues.map((d: any) => ({ value: d.id, nome: d.dueNumber, codigo: d.numeroOficial ?? null }));
      this.incoterms = r.incoterms;
      this.moedas = r.moedas;
      this.unidades = r.unidades;
      const op: InvoiceOptions | undefined = r.opcoes?.[0];
      if (op) {
        this.formasPagamento = op.formasPagamento ?? [];
        this.condicoesVenda = op.condicoesVenda ?? [];
      }
      this.items.clear();
      for (const it of r.itens as InvoiceProduct[]) this.items.push(this.newItem(it));
      this.form.controls.buyerId.valueChanges.subscribe((id) => {
        const end = id ? this.enderecoComprador.get(id) : undefined;
        if (end && !this.form.value.buyerAddress) this.form.patchValue({ buyerAddress: end });
      });
      this.form.controls.exchangeRate.valueChanges.subscribe(() => {
        if (this.form.controls.exchangeRate.dirty) this.form.patchValue({ exchangeRateSource: 'MANUAL' }, { emitEvent: false });
      });
      this.loading = false;
      this.cdr.markForCheck();
    });
  }

  private patch(i: Invoice): void {
    this.inv = i;
    this.form.patchValue({
      invoiceNumber: i.invoiceNumber ?? '',
      exporterName: i.exporterName ?? '',
      exporterCnpj: i.exporterCnpj ?? '',
      buyerId: i.buyerId ?? '',
      buyerCountry: i.buyerCountry ?? '',
      buyerAddress: i.buyerAddress ?? '',
      portOrigin: i.portOrigin ?? '',
      portDestination: i.portDestination ?? '',
      incoterm: i.incoterm ?? '',
      paymentMethod: i.paymentMethod ?? '',
      saleCondition: i.saleCondition ?? '',
      issueDate: parseIso(i.issueDate),
      contractNumber: i.contractNumber ?? '',
      packingListNumber: i.packingListNumber ?? '',
      currency: i.currency ?? '',
      exchangeRate: i.exchangeRate ?? null,
      exchangeRateDate: parseIso(i.exchangeRateDate),
      exchangeRateSource: i.exchangeRateSource ?? '',
      exportId: i.exportId ?? '',
      dueId: i.dueId ?? '',
      freight: i.freight ?? 0,
      insurance: i.insurance ?? 0,
      otherExpenses: i.otherExpenses ?? 0,
      discount: i.discount ?? 0
    });
    this.form.markAsPristine();
  }

  // --- Totais ao vivo ---
  private num(v: unknown): number { const n = Number(v); return isFinite(n) ? n : 0; }
  lineTotal(i: number): number {
    const v = this.items.at(i).getRawValue();
    return this.num(v.quantity) * this.num(v.unitPrice);
  }
  get subtotal(): number { return this.items.controls.reduce((s, _, i) => s + this.lineTotal(i), 0); }
  get total(): number {
    const v = this.form.getRawValue();
    return Math.max(0, this.subtotal + this.num(v.freight) + this.num(v.insurance) + this.num(v.otherExpenses) - this.num(v.discount));
  }
  get totalQty(): number { return this.items.getRawValue().reduce((s, x) => s + this.num(x.quantity), 0); }
  get totalNet(): number { return this.items.getRawValue().reduce((s, x) => s + this.num(x.netWeightKg), 0); }
  get totalGross(): number { return this.items.getRawValue().reduce((s, x) => s + this.num(x.grossWeightKg), 0); }

  addItem(): void { this.items.push(this.newItem()); }
  removeItem(i: number): void { this.items.removeAt(i); }

  buscarPtax(): void {
    const v = this.form.getRawValue();
    const moeda = v.currency;
    if (!moeda) return;
    const data = isoDate(v.exchangeRateDate ?? v.issueDate ?? new Date());
    this.ptaxLoading = true;
    this.ptaxError = '';
    this.integracoes.ptaxCotacao(moeda, data as string).subscribe({
      next: (c) => {
        this.ptaxLoading = false;
        const taxa = c.cotacaoVenda ?? null;
        if (taxa === null || taxa === undefined) {
          this.ptaxError = 'Sem cotação PTAX para a data informada.';
        } else {
          this.form.patchValue({
            exchangeRate: taxa,
            exchangeRateDate: parseIso(c.dataCotacao ?? (data as string)),
            exchangeRateSource: 'BCB_PTAX'
          }, { emitEvent: false });
          this.form.markAsDirty();
        }
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.ptaxLoading = false;
        this.ptaxError = apiErrorMessage(err, 'Erro ao buscar a PTAX.');
        this.cdr.markForCheck();
      }
    });
  }

  reload(): void {
    this.error = '';
    this.conflict = false;
    this.loading = true;
    forkJoin({ inv: this.svc.obter(this.inv.id), itens: this.svc.itens(this.inv.id) }).subscribe({
      next: (r) => {
        this.patch(r.inv);
        this.items.clear();
        for (const it of r.itens) this.items.push(this.newItem(it));
        this.loading = false;
        this.cdr.markForCheck();
      },
      error: (err) => { this.error = apiErrorMessage(err, 'Erro ao recarregar a invoice.'); this.loading = false; }
    });
  }

  save(): void {
    if (this.form.invalid || this.saving) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const nn = (s: string | null | undefined) => (s && s.trim() !== '' ? s.trim() : null);
    const body: InvoiceWriteRequest = {
      invoiceNumber: nn(v.invoiceNumber),
      exporterName: nn(v.exporterName),
      exporterCnpj: nn(v.exporterCnpj),
      buyerId: nn(v.buyerId),
      buyerAddress: nn(v.buyerAddress),
      buyerCountry: nn(v.buyerCountry),
      portOrigin: nn(v.portOrigin),
      portDestination: nn(v.portDestination),
      incoterm: nn(v.incoterm),
      paymentMethod: nn(v.paymentMethod),
      saleCondition: nn(v.saleCondition),
      currency: nn(v.currency),
      exchangeRate: v.exchangeRate ?? null,
      exchangeRateDate: isoDate(v.exchangeRateDate) ?? null,
      exchangeRateSource: v.exchangeRateSource || null,
      issueDate: isoDate(v.issueDate) ?? null,
      freight: this.num(v.freight),
      insurance: this.num(v.insurance),
      discount: this.num(v.discount),
      otherExpenses: this.num(v.otherExpenses),
      contractNumber: nn(v.contractNumber),
      exportId: nn(v.exportId),
      dueId: nn(v.dueId),
      packingListNumber: nn(v.packingListNumber),
      version: this.inv.version
    };
    const itens: InvoiceProduct[] = v.items.map((x) => ({
      id: x.id || undefined,
      productId: nn(x.productId),
      productName: nn(x.productName),
      commercialDescription: nn(x.commercialDescription),
      technicalDescription: nn(x.technicalDescription),
      ncm: nn(x.ncm),
      quantity: this.num(x.quantity),
      unit: nn(x.unit),
      netWeightKg: this.num(x.netWeightKg),
      grossWeightKg: this.num(x.grossWeightKg),
      unitPrice: this.num(x.unitPrice),
      countryOrigin: nn(x.countryOrigin),
      lot: nn(x.lot)
    }));
    this.saving = true;
    this.error = '';
    this.conflict = false;
    this.svc.atualizar(this.inv.id, body).pipe(
      switchMap((h) => {
        this.inv = h;
        return this.svc.salvarItens(h.id, itens);
      }),
      switchMap(() => this.svc.obter(this.inv.id))
    ).subscribe({
      next: (c) => { this.saving = false; this.dialogRef.close(c); },
      error: (err: HttpErrorResponse) => {
        this.saving = false;
        this.conflict = err?.status === 409;
        this.error = this.conflict
          ? 'Esta invoice foi alterada por outra pessoa. Recarregue para ver a versão atual.'
          : apiErrorMessage(err, 'Erro ao salvar a invoice.');
        this.cdr.markForCheck();
      }
    });
  }
}
