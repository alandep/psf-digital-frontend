import { ChangeDetectorRef, Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormArray, FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { forkJoin, of, catchError, OperatorFunction, switchMap } from 'rxjs';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';

import { PACKING_LISTS_SERVICE } from '../../../../services/packing-lists/packing-lists-service.token';
import { INVOICES_SERVICE } from '../../../../services/invoices/invoices-service.token';
import { ReferenciasHttpService } from '../../../../services/referencias/referencias-http.service';
import { ProdutoHttpService } from '../../../../services/produto/produto-http.service';
import { ImportadorHttpService } from '../../../../services/importador/importador-http.service';
import { apiErrorMessage } from '../../../../services/finance/finance-utils';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import {
  PackingList, PackingListItem, PackingListOption, PackingListOptions, PackingListWriteRequest
} from '../../../../../types/packing-list';
import { isoDate, parseIso } from '../packing-list-utils';

export interface PackingListFormDialogData {
  item: PackingList;
  options: PackingListOptions | null;
}

interface ProdutoInfo { name: string; ncm: string; description: string; }

@Component({
  selector: 'app-packing-list-form-dialog',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatIconModule, MatFormFieldModule,
    MatInputModule, MatSelectModule, MatDatepickerModule, MatProgressBarModule, MatTooltipModule,
    RefAutocompleteComponent
  ],
  providers: PT_BR_DATE_PROVIDERS,
  template: `
    <h2 mat-dialog-title>Editar Packing List {{ pl.packingListNumber }}</h2>
    <mat-progress-bar *ngIf="loading || saving" mode="indeterminate"></mat-progress-bar>
    <mat-dialog-content class="form-body">
      <div class="error-banner" *ngIf="error">
        <mat-icon>error_outline</mat-icon>
        <span>{{ error }}</span>
        <button mat-button type="button" *ngIf="conflict" (click)="reload()">Recarregar</button>
      </div>

      <form [formGroup]="form" (ngSubmit)="save()">
        <h3 class="group-title">Dados gerais</h3>
        <div class="grid">
          <app-ref-autocomplete label="Invoice vinculada" formControlName="linkedInvoiceId" [options]="invoices"
                                [loading]="loading" placeholder="Buscar invoice..."></app-ref-autocomplete>
          <app-ref-autocomplete label="Comprador" formControlName="buyerId" [options]="compradores"
                                [loading]="loading" placeholder="Buscar comprador..."></app-ref-autocomplete>
          <app-ref-autocomplete label="País do comprador" formControlName="buyerCountry" [options]="paises"
                                [loading]="loading" placeholder="Buscar país..."></app-ref-autocomplete>
          <app-ref-autocomplete label="Porto de origem" formControlName="portOrigin" [options]="portos"
                                [loading]="loading" placeholder="Buscar porto..."></app-ref-autocomplete>
          <app-ref-autocomplete label="Porto de destino" formControlName="portDestination" [options]="portos"
                                [loading]="loading" placeholder="Buscar porto..."></app-ref-autocomplete>
          <mat-form-field appearance="outline">
            <mat-label>Data de emissão</mat-label>
            <input matInput [matDatepicker]="issuePicker" formControlName="issueDate" placeholder="dd/mm/aaaa"
                   (click)="issuePicker.open()">
            <mat-datepicker-toggle matIconSuffix [for]="issuePicker"></mat-datepicker-toggle>
            <mat-datepicker #issuePicker></mat-datepicker>
            <mat-error>Data inválida</mat-error>
          </mat-form-field>
        </div>
        <div class="grid grid-wide">
          <mat-form-field appearance="outline">
            <mat-label>Observações</mat-label>
            <textarea matInput rows="2" formControlName="observations" maxlength="1000"></textarea>
          </mat-form-field>
        </div>

        <h3 class="group-title">Itens</h3>
        <div class="items" formArrayName="items">
          <div class="items-head">
            <span>Produto</span><span>Descrição</span><span>NCM</span><span>Qtd.</span><span>Unidade</span>
            <span>Tipo de embalagem</span><span>Volumes</span><span>Dimensões</span><span>Marcas</span>
            <span>Peso líq. (kg)</span><span>Peso bruto (kg)</span><span></span>
          </div>
          <div class="item-row" *ngFor="let row of items.controls; let i = index" [formGroupName]="i">
            <app-ref-autocomplete label="Produto" formControlName="productId" [options]="produtos"
                                  [loading]="loading" placeholder="Buscar..."></app-ref-autocomplete>
            <mat-form-field appearance="outline">
              <mat-label>Descrição</mat-label>
              <input matInput formControlName="description" maxlength="500">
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
              <mat-label>Embalagem</mat-label>
              <mat-select formControlName="packageType">
                <mat-option [value]="''">-</mat-option>
                <mat-option *ngFor="let t of tiposEmbalagem" [value]="t.value">{{ t.label }}</mat-option>
              </mat-select>
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Volumes</mat-label>
              <input matInput type="number" min="0" step="1" formControlName="packageCount">
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Dimensões</mat-label>
              <input matInput formControlName="dimensions" maxlength="100">
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Marcas</mat-label>
              <input matInput formControlName="marks" maxlength="200">
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Líquido</mat-label>
              <input matInput type="number" min="0" step="any" formControlName="netWeight">
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Bruto</mat-label>
              <input matInput type="number" min="0" step="any" formControlName="grossWeight">
            </mat-form-field>
            <button mat-icon-button type="button" (click)="removeItem(i)" matTooltip="Remover item">
              <mat-icon>delete</mat-icon>
            </button>
          </div>
          <button mat-stroked-button type="button" (click)="addItem()"><mat-icon>add</mat-icon> Adicionar item</button>
        </div>

        <div class="totals">
          <div><span>Volumes</span><strong>{{ totalPackages | number:'1.0-0' }}</strong></div>
          <div><span>Peso líquido</span><strong>{{ totalNet | number:'1.0-3' }} kg</strong></div>
          <div><span>Peso bruto</span><strong>{{ totalGross | number:'1.0-3' }} kg</strong></div>
          <div *ngIf="invoiceGross > 0 && !invoiceChanged">
            <span>Peso bruto da invoice</span><strong>{{ invoiceGross | number:'1.0-3' }} kg</strong>
          </div>
          <div *ngIf="discrepancy !== null">
            <span>Discrepância de peso bruto</span>
            <strong [class.danger]="discrepancy > 3" [class.warn]="discrepancy > 1 && discrepancy <= 3">
              {{ discrepancy | number:'1.2-2' }}%
            </strong>
          </div>
        </div>
        <div class="hint">Os totais e a discrepância são recalculados e confirmados pelo servidor ao salvar.</div>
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
    .grid-wide { grid-template-columns: 1fr; }
    mat-form-field { width: 100%; }
    .hint { color: #757575; font-size: 12px; }
    .error-banner { display: flex; align-items: center; gap: 8px; padding: 8px 12px; margin-bottom: 8px;
      background: #fdecea; color: #b71c1c; border-radius: 4px; }
    .items { overflow-x: auto; }
    .items-head, .item-row { display: grid; min-width: 1300px; gap: 0 8px; align-items: start;
      grid-template-columns: 1.4fr 1.3fr 0.9fr 0.7fr 1fr 1.1fr 0.7fr 1fr 1fr 0.8fr 0.8fr 40px; }
    .items-head { font-size: 12px; color: #616161; font-weight: 600; padding-bottom: 4px; }
    .totals { display: flex; gap: 24px; flex-wrap: wrap; margin: 12px 0 4px; padding: 8px 12px; background: #f5f9ff; border-radius: 6px; }
    .totals div { display: flex; flex-direction: column; }
    .totals span { font-size: 12px; color: #616161; }
    .totals .danger { color: #f44336; }
    .totals .warn { color: #ff9800; }
    @media (max-width: 1000px) { .grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
    @media (max-width: 640px) { .grid { grid-template-columns: 1fr; } }
  `]
})
export class PackingListFormDialogComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly svc = inject(PACKING_LISTS_SERVICE);
  private readonly invoiceSvc = inject(INVOICES_SERVICE);
  private readonly refs = inject(ReferenciasHttpService);
  private readonly produtoSvc = inject(ProdutoHttpService);
  private readonly importadorSvc = inject(ImportadorHttpService);
  readonly dialogRef = inject(MatDialogRef<PackingListFormDialogComponent, PackingList>);
  private readonly data = inject<PackingListFormDialogData>(MAT_DIALOG_DATA);

  pl: PackingList = this.data.item;
  tiposEmbalagem: PackingListOption[] = this.data.options?.tiposEmbalagem ?? [];

  invoices: RefOption[] = [];
  produtos: RefOption[] = [];
  paises: RefOption[] = [];
  portos: RefOption[] = [];
  compradores: RefOption[] = [];
  unidades: RefOption[] = [];
  private produtoInfo = new Map<string, ProdutoInfo>();

  loading = true;
  saving = false;
  error = '';
  conflict = false;

  form = this.fb.group({
    linkedInvoiceId: [''],
    buyerId: [''],
    buyerCountry: [''],
    portOrigin: [''],
    portDestination: [''],
    issueDate: [null as Date | null],
    observations: [''],
    items: this.fb.array([] as ReturnType<PackingListFormDialogComponent['newItem']>[])
  });

  get items(): FormArray<ReturnType<PackingListFormDialogComponent['newItem']>> {
    return this.form.controls.items as FormArray<ReturnType<PackingListFormDialogComponent['newItem']>>;
  }

  newItem(p?: Partial<PackingListItem>) {
    const g = this.fb.group({
      id: [p?.id ?? ''],
      productId: [p?.productId ?? ''],
      productName: [p?.productName ?? ''],
      description: [p?.description ?? ''],
      ncm: [p?.ncm ?? ''],
      quantity: [p?.quantity ?? 0, [Validators.min(0)]],
      unit: [p?.unit ?? ''],
      packageType: [p?.packageType ?? ''],
      packageCount: [p?.packageCount ?? 0, [Validators.min(0)]],
      dimensions: [p?.dimensions ?? ''],
      marks: [p?.marks ?? ''],
      netWeight: [p?.netWeight ?? 0, [Validators.min(0)]],
      grossWeight: [p?.grossWeight ?? 0, [Validators.min(0)]]
    });
    g.controls.productId.valueChanges.subscribe((id) => {
      const info = id ? this.produtoInfo.get(id) : undefined;
      if (info) g.patchValue({ productName: info.name, ncm: info.ncm, description: info.description });
    });
    return g;
  }

  ngOnInit(): void {
    this.patch(this.pl);
    const safe = (label: string): OperatorFunction<any, any[]> => catchError((err) => {
      this.error = apiErrorMessage(err, `Não foi possível carregar ${label}.`);
      return of([] as any[]);
    });
    forkJoin({
      invoices: this.invoiceSvc.listar().pipe(safe('as invoices')),
      produtos: this.produtoSvc.listar().pipe(safe('os produtos')),
      paises: this.refs.paises().pipe(safe('os países')),
      portos: this.refs.portos().pipe(safe('os portos')),
      compradores: this.importadorSvc.listar().pipe(safe('os compradores')),
      unidades: this.refs.unidades().pipe(safe('as unidades')),
      itens: this.svc.itens(this.pl.id).pipe(safe('os itens')),
      opcoes: this.data.options ? of([this.data.options]) : this.svc.opcoes().pipe(
        catchError((err) => {
          this.error = apiErrorMessage(err, 'Não foi possível carregar as opções.');
          return of(null);
        }),
        switchMap((o) => of(o ? [o] : []))
      )
    }).subscribe((r: any) => {
      this.invoices = r.invoices.map((i: any) => ({ value: i.id, nome: i.invoiceNumber, codigo: i.buyerName || null }));
      this.produtoInfo = new Map(r.produtos.map((p: any) => [p.id, {
        name: p.name ?? '', ncm: p.ncm ?? '', description: p.description ?? p.name ?? ''
      }]));
      this.produtos = r.produtos.filter((p: any) => !!p.name).map((p: any) => ({ value: p.id, nome: p.name, codigo: p.ncm }));
      this.paises = r.paises.filter((p: RefOption) => !!p.codigo)
        .map((p: RefOption) => ({ value: p.codigo as string, nome: p.nome, codigo: p.codigo }));
      this.portos = r.portos.map((p: RefOption) => ({ value: p.nome, nome: p.nome, codigo: p.codigo }));
      this.compradores = r.compradores.filter((i: any) => !!i.name)
        .map((i: any) => ({ value: i.id, nome: i.name, codigo: i.document ?? null }));
      this.unidades = r.unidades;
      const op: PackingListOptions | undefined = r.opcoes?.[0];
      if (op?.tiposEmbalagem) this.tiposEmbalagem = op.tiposEmbalagem;
      this.items.clear();
      for (const it of r.itens as PackingListItem[]) this.items.push(this.newItem(it));
      this.loading = false;
      this.cdr.markForCheck();
    });
  }

  private patch(p: PackingList): void {
    this.pl = p;
    this.form.patchValue({
      linkedInvoiceId: p.linkedInvoiceId ?? '',
      buyerId: p.buyerId ?? '',
      buyerCountry: p.buyerCountry ?? '',
      portOrigin: p.portOrigin ?? '',
      portDestination: p.portDestination ?? '',
      issueDate: parseIso(p.issueDate),
      observations: p.observations ?? ''
    });
    this.form.markAsPristine();
  }

  // --- Totais ao vivo ---
  private num(v: unknown): number { const n = Number(v); return isFinite(n) ? n : 0; }
  get totalPackages(): number { return this.items.getRawValue().reduce((s, x) => s + this.num(x.packageCount), 0); }
  get totalNet(): number { return this.items.getRawValue().reduce((s, x) => s + this.num(x.netWeight), 0); }
  get totalGross(): number { return this.items.getRawValue().reduce((s, x) => s + this.num(x.grossWeight), 0); }
  get invoiceGross(): number { return this.num(this.pl.invoiceGrossWeight); }
  get invoiceChanged(): boolean { return (this.form.value.linkedInvoiceId ?? '') !== (this.pl.linkedInvoiceId ?? ''); }
  get discrepancy(): number | null {
    if (this.invoiceChanged || this.invoiceGross <= 0) return null;
    return Math.abs(this.totalGross - this.invoiceGross) / this.invoiceGross * 100;
  }

  addItem(): void { this.items.push(this.newItem()); }
  removeItem(i: number): void { this.items.removeAt(i); }

  reload(): void {
    this.error = '';
    this.conflict = false;
    this.loading = true;
    forkJoin({ pl: this.svc.obter(this.pl.id), itens: this.svc.itens(this.pl.id) }).subscribe({
      next: (r) => {
        this.patch(r.pl);
        this.items.clear();
        for (const it of r.itens) this.items.push(this.newItem(it));
        this.loading = false;
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.error = apiErrorMessage(err, 'Erro ao recarregar a packing list.');
        this.loading = false;
        this.cdr.markForCheck();
      }
    });
  }

  save(): void {
    if (this.form.invalid || this.saving) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const nn = (s: string | null | undefined) => (s && s.trim() !== '' ? s.trim() : null);
    const body: PackingListWriteRequest = {
      linkedInvoiceId: nn(v.linkedInvoiceId),
      buyerId: nn(v.buyerId),
      buyerCountry: nn(v.buyerCountry),
      portOrigin: nn(v.portOrigin),
      portDestination: nn(v.portDestination),
      issueDate: isoDate(v.issueDate) ?? null,
      observations: nn(v.observations),
      version: this.pl.version
    };
    const itens: PackingListItem[] = v.items.map((x) => ({
      id: x.id || undefined,
      productId: nn(x.productId),
      productName: x.productName ?? '',
      description: x.description ?? '',
      ncm: x.ncm ?? '',
      quantity: this.num(x.quantity),
      unit: x.unit ?? '',
      packageType: x.packageType ?? '',
      packageCount: this.num(x.packageCount),
      dimensions: x.dimensions ?? '',
      marks: x.marks ?? '',
      netWeight: this.num(x.netWeight),
      grossWeight: this.num(x.grossWeight)
    }));
    this.saving = true;
    this.error = '';
    this.conflict = false;
    this.svc.atualizar(this.pl.id, body).pipe(
      switchMap((h) => {
        this.pl = h;
        return this.svc.salvarItens(h.id, itens);
      }),
      switchMap(() => this.svc.obter(this.pl.id))
    ).subscribe({
      next: (c) => { this.saving = false; this.dialogRef.close(c); },
      error: (err: HttpErrorResponse) => {
        this.saving = false;
        this.conflict = err?.status === 409;
        this.error = this.conflict
          ? 'Esta packing list foi alterada por outra pessoa. Recarregue para ver a versão atual.'
          : apiErrorMessage(err, 'Erro ao salvar a packing list.');
        this.cdr.markForCheck();
      }
    });
  }
}
