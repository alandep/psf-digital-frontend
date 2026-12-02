import { ChangeDetectorRef, Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { forkJoin, of, catchError, OperatorFunction, switchMap, Observable } from 'rxjs';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatChipInputEvent, MatChipsModule } from '@angular/material/chips';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatProgressBarModule } from '@angular/material/progress-bar';

import { BILLS_OF_LADING_SERVICE } from '../../../../services/bills-of-lading/bills-of-lading-service.token';
import { INVOICES_SERVICE } from '../../../../services/invoices/invoices-service.token';
import { EXPORTACAO_SERVICE } from '../../../../services/exportacao/exportacao-service.token';
import { DUE_SERVICE } from '../../../../services/due/due-service.token';
import { LOGISTICS_SERVICE } from '../../../../services/logistics/logistics-service.token';
import { LogisticsRegistrosHttpService } from '../../../../services/logistics/logistics-registros-http.service';
import { ReferenciasHttpService } from '../../../../services/referencias/referencias-http.service';
import { ImportadorHttpService } from '../../../../services/importador/importador-http.service';
import { EmpresaHttpService } from '../../../../services/empresa/empresa-http.service';
import { apiErrorMessage } from '../../../../services/finance/finance-utils';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import { BillOfLading, BLOption, BLOptions, BLStatus, BLType, BLWriteRequest } from '../../../../../types/bill-of-lading';
import {
  STATUS_FALLBACK_LABEL, TYPE_FALLBACK_LABEL, isoContainerValido, isoDate, parseIso, statusPermitidos
} from '../bl-utils';

export interface BlFormDialogData {
  bl: BillOfLading;
  options: BLOptions | null;
}

const FRETE_FALLBACK: BLOption[] = [
  { value: 'PREPAID', label: 'Prepaid' },
  { value: 'COLLECT', label: 'Collect' }
];

function listaOuVazia(label: string, setErr: (m: string) => void): OperatorFunction<any, any[]> {
  return catchError((err) => {
    setErr(apiErrorMessage(err, `Não foi possível carregar ${label}.`));
    return of([] as any[]);
  });
}

@Component({
  selector: 'app-bl-form-dialog',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatIconModule, MatFormFieldModule,
    MatInputModule, MatSelectModule, MatChipsModule, MatDatepickerModule, MatProgressBarModule,
    RefAutocompleteComponent
  ],
  providers: PT_BR_DATE_PROVIDERS,
  template: `
    <div class="bl-form-dialog">
      <div class="dialog-hero">
        <div class="hero-title">
          <mat-icon class="hero-icon">sailing</mat-icon>
          <div class="hero-text">
            <h2>Editar BL {{ bl.blNumber }}</h2>
            <p class="hero-subtitle">Preencha os dados do conhecimento de embarque</p>
          </div>
        </div>
        <div class="hero-actions">
          <button mat-icon-button type="button" class="hero-btn" (click)="dialogRef.close()" [disabled]="saving">
            <mat-icon>close</mat-icon>
          </button>
        </div>
      </div>
      <mat-progress-bar *ngIf="loading || saving" mode="indeterminate"></mat-progress-bar>

      <mat-dialog-content class="dialog-body">
        <div class="error-banner" *ngIf="error">
          <mat-icon>error_outline</mat-icon>
          <span>{{ error }}</span>
          <button mat-button type="button" *ngIf="conflict" (click)="reload()">Recarregar</button>
        </div>

        <form [formGroup]="form" (ngSubmit)="save()">
          <h3 class="form-section-title">Identificação</h3>
          <div class="form-grid">
            <mat-form-field appearance="outline">
              <mat-label>Número do BL</mat-label>
              <input matInput formControlName="blNumber" maxlength="60">
              <mat-error>Informe o número do BL</mat-error>
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Tipo</mat-label>
              <mat-select formControlName="type">
                <mat-option *ngFor="let t of tipos" [value]="t.value">{{ t.label }}</mat-option>
              </mat-select>
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Status</mat-label>
              <mat-select formControlName="status">
                <mat-option *ngFor="let s of statusOpcoes" [value]="s.value">{{ s.label }}</mat-option>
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
              <mat-label>Embarcado a bordo em</mat-label>
              <input matInput [matDatepicker]="shippedPicker" formControlName="shippedOnBoard" placeholder="dd/mm/aaaa"
                     (click)="shippedPicker.open()">
              <mat-datepicker-toggle matIconSuffix [for]="shippedPicker"></mat-datepicker-toggle>
              <mat-datepicker #shippedPicker></mat-datepicker>
              <mat-error>Data inválida</mat-error>
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Termos de frete</mat-label>
              <mat-select formControlName="freightTerms">
                <mat-option [value]="''">-</mat-option>
                <mat-option *ngFor="let f of termosFrete" [value]="f.value">{{ f.label }}</mat-option>
              </mat-select>
            </mat-form-field>
          </div>

          <h3 class="form-section-title">Partes</h3>
          <div class="form-grid">
            <app-ref-autocomplete label="Shipper" formControlName="shipper" [options]="shippers"
                                  [loading]="loading" placeholder="Buscar entidade..."></app-ref-autocomplete>
            <app-ref-autocomplete label="Consignee" formControlName="consigneeId" [options]="clientes"
                                  [loading]="loading" placeholder="Buscar cliente..."></app-ref-autocomplete>
            <app-ref-autocomplete label="Notify Party" formControlName="notifyPartyId" [options]="clientes"
                                  [loading]="loading" placeholder="Buscar cliente..."></app-ref-autocomplete>
          </div>

          <h3 class="form-section-title">Transporte</h3>
          <div class="form-grid">
            <app-ref-autocomplete label="Navio" formControlName="vesselId" [options]="navios"
                                  [loading]="loading" placeholder="Buscar navio..."></app-ref-autocomplete>
            <mat-form-field appearance="outline">
              <mat-label>Viagem</mat-label>
              <input matInput formControlName="voyage" maxlength="60">
            </mat-form-field>
            <app-ref-autocomplete label="Transportadora" formControlName="carrierId" [options]="transportadoras"
                                  [loading]="loading" placeholder="Buscar transportadora..."></app-ref-autocomplete>
            <app-ref-autocomplete label="Porto de embarque" formControlName="portLoading" [options]="portos"
                                  [loading]="loading" placeholder="Buscar porto..."></app-ref-autocomplete>
            <app-ref-autocomplete label="Porto de descarga" formControlName="portDischarge" [options]="portos"
                                  [loading]="loading" placeholder="Buscar porto..."></app-ref-autocomplete>
            <app-ref-autocomplete label="Local de entrega" formControlName="placeDelivery" [options]="portos"
                                  [loading]="loading" placeholder="Buscar local..."></app-ref-autocomplete>
          </div>

          <h3 class="form-section-title">Carga</h3>
          <div class="form-grid">
            <mat-form-field appearance="outline" class="full-span">
              <mat-label>Containers (ISO 6346, ex.: MSKU1234565)</mat-label>
              <mat-chip-grid #chipGrid aria-label="Containers">
                <mat-chip-row *ngFor="let c of containers" (removed)="removerContainer(c)">
                  {{ c }}
                  <button matChipRemove type="button" [attr.aria-label]="'Remover ' + c"><mat-icon>cancel</mat-icon></button>
                </mat-chip-row>
              </mat-chip-grid>
              <input placeholder="Digite o código e tecle Enter" [matChipInputFor]="chipGrid"
                     [matChipInputSeparatorKeyCodes]="separadores" [matChipInputAddOnBlur]="true"
                     (matChipInputTokenEnd)="adicionarContainer($event)" (input)="uppercase($event)">
              <mat-hint>4 letras + 7 dígitos com dígito verificador válido, sem repetição</mat-hint>
            </mat-form-field>
            <div class="chip-error full-span" *ngIf="containerErro">{{ containerErro }}</div>
            <mat-form-field appearance="outline">
              <mat-label>Peso bruto (kg)</mat-label>
              <input matInput type="number" min="0" step="any" formControlName="grossWeight">
              <mat-error>Informe um valor maior ou igual a zero</mat-error>
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Medição (m³)</mat-label>
              <input matInput type="number" min="0" step="any" formControlName="measurement">
              <mat-error>Informe um valor maior ou igual a zero</mat-error>
            </mat-form-field>
            <div></div>
            <mat-form-field appearance="outline" class="full-span">
              <mat-label>Descrição da carga</mat-label>
              <textarea matInput rows="2" formControlName="description" maxlength="2000"></textarea>
            </mat-form-field>
          </div>

          <h3 class="form-section-title">Vínculos</h3>
          <div class="form-grid">
            <app-ref-autocomplete label="Exportação" formControlName="linkedExportId" [options]="exportacoes"
                                  [loading]="loading" placeholder="Buscar exportação..."></app-ref-autocomplete>
            <app-ref-autocomplete label="Invoice" formControlName="linkedInvoiceId" [options]="invoices"
                                  [loading]="loading" placeholder="Buscar invoice..."></app-ref-autocomplete>
            <app-ref-autocomplete label="DU-E" formControlName="linkedDueId" [options]="dues"
                                  [loading]="loading" placeholder="Buscar DU-E..."></app-ref-autocomplete>
            <app-ref-autocomplete label="Embarque" formControlName="linkedEmbarqueId" [options]="embarques"
                                  [loading]="loading" placeholder="Buscar embarque..."></app-ref-autocomplete>
            <mat-form-field appearance="outline" class="full-span">
              <mat-label>Observações</mat-label>
              <textarea matInput rows="2" formControlName="observations" maxlength="1000"></textarea>
            </mat-form-field>
          </div>
        </form>
      </mat-dialog-content>

      <mat-dialog-actions align="end" class="dialog-footer">
        <button mat-button type="button" (click)="dialogRef.close()" [disabled]="saving">Cancelar</button>
        <button mat-raised-button color="primary" type="button" (click)="save()"
                [disabled]="saving || loading || form.invalid">
          <mat-icon>save</mat-icon> Salvar
        </button>
      </mat-dialog-actions>
    </div>
  `,
  styleUrls: ['./bl-form-dialog.component.scss']
})
export class BlFormDialogComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly svc = inject(BILLS_OF_LADING_SERVICE);
  private readonly invoiceSvc = inject(INVOICES_SERVICE);
  private readonly exportSvc = inject(EXPORTACAO_SERVICE);
  private readonly dueSvc = inject(DUE_SERVICE);
  private readonly logistics = inject(LOGISTICS_SERVICE);
  private readonly registros = inject(LogisticsRegistrosHttpService);
  private readonly refs = inject(ReferenciasHttpService);
  private readonly importadorSvc = inject(ImportadorHttpService);
  private readonly empresaSvc = inject(EmpresaHttpService);
  readonly dialogRef = inject(MatDialogRef<BlFormDialogComponent, BillOfLading>);
  private readonly data = inject<BlFormDialogData>(MAT_DIALOG_DATA);

  bl: BillOfLading = this.data.bl;
  options: BLOptions | null = this.data.options;

  separadores = [13, 188, 32];
  containers: string[] = [];
  containerErro = '';

  shippers: RefOption[] = [];
  clientes: RefOption[] = [];
  navios: RefOption[] = [];
  transportadoras: RefOption[] = [];
  portos: RefOption[] = [];
  exportacoes: RefOption[] = [];
  invoices: RefOption[] = [];
  dues: RefOption[] = [];
  embarques: RefOption[] = [];

  loading = true;
  saving = false;
  error = '';
  conflict = false;

  form = this.fb.group({
    blNumber: ['', [Validators.required, Validators.maxLength(60)]],
    type: ['OBL' as BLType, Validators.required],
    status: ['DRAFT' as BLStatus, Validators.required],
    issueDate: [null as Date | null],
    shippedOnBoard: [null as Date | null],
    freightTerms: [''],
    shipper: [''],
    consigneeId: [''],
    notifyPartyId: [''],
    vesselId: [''],
    voyage: [''],
    carrierId: [''],
    portLoading: [''],
    portDischarge: [''],
    placeDelivery: [''],
    grossWeight: [0, [Validators.min(0), this.numeroValido]],
    measurement: [0, [Validators.min(0), this.numeroValido]],
    description: [''],
    linkedExportId: [''],
    linkedInvoiceId: [''],
    linkedDueId: [''],
    linkedEmbarqueId: [''],
    observations: ['']
  });

  private numeroValido(c: AbstractControl): ValidationErrors | null {
    const v = c.value;
    return v === null || v === '' || isFinite(Number(v)) ? null : { numero: true };
  }

  get tipos(): BLOption[] {
    const t = this.options?.tipos;
    return t?.length ? t : (Object.keys(TYPE_FALLBACK_LABEL) as BLType[]).map((v) => ({ value: v, label: v }));
  }
  get termosFrete(): BLOption[] {
    const t = this.options?.termosFrete;
    return t?.length ? t : FRETE_FALLBACK;
  }
  /** Status atual + os próximos permitidos pelo fluxo do tipo escolhido. */
  get statusOpcoes(): BLOption[] {
    const type = (this.form.value.type ?? this.bl.type) as BLType;
    const lista: BLStatus[] = [this.bl.status, ...statusPermitidos(this.bl.status, type)];
    return lista.map((s) => ({
      value: s,
      label: this.options?.status.find((o) => o.value === s)?.label ?? STATUS_FALLBACK_LABEL[s]
    }));
  }

  ngOnInit(): void {
    this.patch(this.bl);
    const err = (m: string) => { this.error = m; };
    forkJoin({
      shippers: this.empresaSvc.getEmpresas().pipe(listaOuVazia('as entidades legais', err)),
      clientes: this.importadorSvc.listar().pipe(listaOuVazia('os clientes', err)),
      navios: this.registros.navios().pipe(listaOuVazia('os navios', err)),
      transportadoras: this.registros.transportadoras().pipe(listaOuVazia('as transportadoras', err)),
      portos: this.refs.portos().pipe(listaOuVazia('os portos', err)),
      exportacoes: this.exportSvc.getExportacoes().pipe(listaOuVazia('as exportações', err)),
      invoices: this.invoiceSvc.listar().pipe(listaOuVazia('as invoices', err)),
      dues: this.dueSvc.listar().pipe(listaOuVazia('as DU-Es', err)),
      embarques: this.logistics.getEmbarques().pipe(listaOuVazia('os embarques', err)),
      opcoes: (this.options ? of(null) : this.svc.opcoes() as Observable<BLOptions | null>).pipe(
        catchError((e) => { this.error = apiErrorMessage(e, 'Não foi possível carregar as opções.'); return of(null); })
      )
    }).subscribe((r: any) => {
      this.shippers = r.shippers.filter((e: any) => !!e.razaoSocial)
        .map((e: any) => ({ value: e.razaoSocial, nome: e.razaoSocial, codigo: e.cnpj ?? null }));
      this.clientes = r.clientes.filter((i: any) => !!i.name)
        .map((i: any) => ({ value: i.id, nome: i.name, codigo: i.document ?? null }));
      this.navios = r.navios.map((n: any) => ({ value: n.id, nome: n.name, codigo: n.imo ?? null }));
      this.transportadoras = r.transportadoras.map((t: any) => ({ value: t.id, nome: t.name, codigo: null }));
      this.portos = r.portos.map((p: RefOption) => ({ value: p.nome, nome: p.nome, codigo: p.codigo }));
      this.exportacoes = r.exportacoes.map((x: any) => ({ value: x.export_id, nome: x.export_number, codigo: x.importer_name ?? null }));
      this.invoices = r.invoices.map((i: any) => ({ value: i.id, nome: i.invoiceNumber, codigo: i.buyerName || null }));
      this.dues = r.dues.map((d: any) => ({ value: d.id, nome: d.dueNumber, codigo: null }));
      this.embarques = r.embarques.map((e: any) => ({ value: e.shipment_id, nome: e.shipment_number, codigo: e.importer_name || null }));
      if (r.opcoes) this.options = r.opcoes as BLOptions;
      this.loading = false;
      this.cdr.markForCheck();
    });
  }

  private patch(b: BillOfLading): void {
    this.bl = b;
    this.containers = [...(b.containers ?? [])];
    this.containerErro = '';
    this.form.patchValue({
      blNumber: b.blNumber ?? '',
      type: b.type,
      status: b.status,
      issueDate: parseIso(b.issueDate),
      shippedOnBoard: parseIso(b.shippedOnBoard),
      freightTerms: b.freightTerms ?? '',
      shipper: b.shipper ?? '',
      consigneeId: b.consigneeId ?? '',
      notifyPartyId: b.notifyPartyId ?? '',
      vesselId: b.vesselId ?? '',
      voyage: b.voyage ?? '',
      carrierId: b.carrierId ?? '',
      portLoading: b.portLoading ?? '',
      portDischarge: b.portDischarge ?? '',
      placeDelivery: b.placeDelivery ?? '',
      grossWeight: b.grossWeight ?? 0,
      measurement: b.measurement ?? 0,
      description: b.description ?? '',
      linkedExportId: b.linkedExportId ?? '',
      linkedInvoiceId: b.linkedInvoiceId ?? '',
      linkedDueId: b.linkedDueId ?? '',
      linkedEmbarqueId: b.linkedEmbarqueId ?? '',
      observations: b.observations ?? ''
    });
    this.form.markAsPristine();
  }

  // --- Containers (chips, ISO 6346) ---
  uppercase(ev: Event): void {
    const input = ev.target as HTMLInputElement;
    input.value = input.value.toUpperCase();
  }

  adicionarContainer(ev: MatChipInputEvent): void {
    const code = (ev.value ?? '').toUpperCase().replace(/[\s-]/g, '');
    if (!code) { ev.chipInput.clear(); return; }
    if (!isoContainerValido(code)) {
      this.containerErro = `Container ${code} inválido: use 4 letras + 7 dígitos com dígito verificador ISO 6346.`;
      return;
    }
    if (this.containers.includes(code)) {
      this.containerErro = `Container ${code} já foi informado.`;
      return;
    }
    this.containerErro = '';
    this.containers.push(code);
    ev.chipInput.clear();
    this.form.markAsDirty();
  }

  removerContainer(c: string): void {
    this.containers = this.containers.filter((x) => x !== c);
    this.containerErro = '';
    this.form.markAsDirty();
  }

  private num(v: unknown): number { const n = Number(v); return isFinite(n) ? n : 0; }

  reload(): void {
    this.error = '';
    this.conflict = false;
    this.loading = true;
    this.svc.obter(this.bl.id).subscribe({
      next: (b) => { this.patch(b); this.loading = false; this.cdr.markForCheck(); },
      error: (err) => {
        this.error = apiErrorMessage(err, 'Erro ao recarregar o BL.');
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
    const body: BLWriteRequest = {
      blNumber: nn(v.blNumber),
      type: v.type as BLType,
      shipper: nn(v.shipper),
      consigneeId: nn(v.consigneeId),
      notifyPartyId: nn(v.notifyPartyId),
      vesselId: nn(v.vesselId),
      voyage: nn(v.voyage),
      carrierId: nn(v.carrierId),
      portLoading: nn(v.portLoading),
      portDischarge: nn(v.portDischarge),
      placeDelivery: nn(v.placeDelivery),
      containers: [...this.containers],
      description: nn(v.description),
      grossWeight: this.num(v.grossWeight),
      measurement: this.num(v.measurement),
      freightTerms: nn(v.freightTerms),
      issueDate: isoDate(v.issueDate) ?? null,
      shippedOnBoard: isoDate(v.shippedOnBoard) ?? null,
      linkedExportId: nn(v.linkedExportId),
      linkedInvoiceId: nn(v.linkedInvoiceId),
      linkedDueId: nn(v.linkedDueId),
      linkedEmbarqueId: nn(v.linkedEmbarqueId),
      observations: nn(v.observations),
      version: this.bl.version
    };
    const novoStatus = v.status as BLStatus;
    this.saving = true;
    this.error = '';
    this.conflict = false;
    const salvar$: Observable<BillOfLading> = this.svc.atualizar(this.bl.id, body).pipe(
      switchMap((b) => {
        this.bl = b;
        return novoStatus !== b.status ? this.svc.mudarStatus(b.id, { status: novoStatus }) : of(b);
      })
    );
    salvar$.subscribe({
      next: (c) => { this.saving = false; this.dialogRef.close(c); },
      error: (err: HttpErrorResponse) => {
        this.saving = false;
        this.conflict = err?.status === 409;
        this.error = this.conflict
          ? 'Este BL foi alterado por outra pessoa. Recarregue para ver a versão atual.'
          : apiErrorMessage(err, 'Erro ao salvar o BL.');
        this.cdr.markForCheck();
      }
    });
  }
}
