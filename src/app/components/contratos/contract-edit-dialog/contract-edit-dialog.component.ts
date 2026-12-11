import { Component, OnInit, inject, Inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatDialogModule, MatDialogRef, MAT_DIALOG_DATA } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSnackBarModule, MatSnackBar } from '@angular/material/snack-bar';
import { MatCardModule } from '@angular/material/card';
import { MatDividerModule } from '@angular/material/divider';
import { forkJoin, of } from 'rxjs';
import { catchError } from 'rxjs/operators';

import { ContratoOpcoes, ContratosHttpService } from '../../../services/contratos/contratos-http.service';
import { TemplatesHttpService } from '../../../services/contratos/templates-http.service';
import { ReferenciasHttpService } from '../../../services/referencias/referencias-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { IMPORTADOR_SERVICE } from '../../../services/importador/importador-service.token';
import { Importador } from '../../../../types/importador';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import { parseIsoDate, toIsoDate } from '../../../shared/date/date-utils';
import { aplicarErrosCampos } from '../../../services/http-erro';
import { Contract, ContractStatus, CONTRACT_STATUS_LABELS } from '../../../../types/contracts';

const ROTULOS: Record<string, string> = {
  contract_number: 'Número',
  exporter_id: 'Exportador',
  customer_id: 'Importador',
  importer_name: 'Importador',
  country_destination: 'País de destino',
  currency: 'Moeda',
  incoterm: 'Incoterm',
  total_value: 'Valor total',
  shipment_date: 'Data de embarque',
  status: 'Status',
  freight_cost: 'Frete',
  insurance_cost: 'Seguro',
  handling_cost: 'Manuseio',
  template_id: 'Template'
};

@Component({
  selector: 'app-contract-edit-dialog',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatDatepickerModule,
    MatIconModule,
    MatProgressSpinnerModule,
    MatSnackBarModule,
    MatCardModule,
    MatDividerModule,
    RefAutocompleteComponent
  ],
  providers: [...PT_BR_DATE_PROVIDERS],
  templateUrl: './contract-edit-dialog.component.html',
  styleUrls: ['./contract-edit-dialog.component.scss']
})
export class ContractEditDialogComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly snackBar = inject(MatSnackBar);
  private readonly contratos = inject(ContratosHttpService);
  private readonly templates = inject(TemplatesHttpService);
  private readonly referencias = inject(ReferenciasHttpService);
  private readonly importadorService = inject(IMPORTADOR_SERVICE);
  private importadoresCadastro: Importador[] = [];
  private readonly dialogRef = inject(MatDialogRef<ContractEditDialogComponent>);

  public form!: FormGroup;
  public isLoading = false;
  public erro: string | null = null;

  public opcoes: ContratoOpcoes | null = null;
  public importadores: RefOption[] = [];
  public paises: RefOption[] = [];
  public portosOrigem: RefOption[] = [];
  public portosDestino: RefOption[] = [];
  public templateOptions: RefOption[] = [];
  public statusOptions: { value: ContractStatus; label: string }[] = [];

  public contract: Contract | null = null;
  public isEditMode = false;

  constructor(@Inject(MAT_DIALOG_DATA) public data: { contract: Contract | null; isEditMode: boolean }) {
    this.contract = this.data.contract;
    this.isEditMode = this.data.isEditMode && !!this.contract?.contract_id;
    this.statusOptions = ContratosHttpService.proximosStatus(this.isEditMode ? this.contract?.status : undefined).map(
      (s) => ({ value: s, label: CONTRACT_STATUS_LABELS[s] })
    );
    this.form = this.fb.group({
      contract_number: [''],
      status: ['Draft' as ContractStatus, Validators.required],
      exporter_id: ['', Validators.required],
      customer_id: ['', Validators.required],
      importer_country: [''],
      country_destination: ['', Validators.required],
      incoterm: ['FOB', Validators.required],
      currency: ['USD', Validators.required],
      total_value: [null as number | null, [Validators.required, Validators.min(0.01)]],
      port_origin: [''],
      port_destination: [''],
      contract_date: [new Date() as Date | null, Validators.required],
      shipment_date: [null as Date | null],
      freight_cost: [0, Validators.min(0)],
      insurance_cost: [0, Validators.min(0)],
      handling_cost: [0, Validators.min(0)],
      template_id: ['']
    });
  }

  ngOnInit(): void {
    const seguro = <T>(o: import('rxjs').Observable<T>, v: T) => o.pipe(catchError(() => of(v)));
    forkJoin({
      opcoes: seguro(this.contratos.getFilterOptions(), null as ContratoOpcoes | null),
      importadores: seguro(this.importadorService.listar(), [] as Importador[]),
      paises: seguro(this.referencias.paises(), [] as RefOption[]),
      origem: seguro(this.referencias.portos('ORIGEM'), [] as RefOption[]),
      destino: seguro(this.referencias.portos('DESTINO'), [] as RefOption[]),
      templates: seguro(this.templates.getTemplates({ active: true }), [])
    }).subscribe((r) => {
      this.opcoes = r.opcoes;
      this.importadoresCadastro = r.importadores ?? [];
      this.importadores = this.importadoresCadastro.map((i) => ({ value: i.id, nome: i.name, codigo: i.document ?? null }));
      this.paises = r.paises;
      this.portosOrigem = r.origem;
      this.portosDestino = r.destino;
      this.templateOptions = r.templates.map((t) => ({ value: t.template_id ?? '', nome: t.template_name, codigo: t.template_code }));
      if (!this.isEditMode && r.opcoes?.exporters.length === 1) {
        this.form.patchValue({ exporter_id: r.opcoes.exporters[0].id });
      }
    });
    if (this.contract) {
      const c = this.contract;
      const k = c.calculated_costs ?? {};
      this.form.patchValue({
        contract_number: this.isEditMode ? c.contract_number : '',
        status: this.isEditMode ? c.status : 'Draft',
        exporter_id: c.exporter_id ?? '',
        customer_id: c.customer_id ?? '',
        importer_country: c.importer_country ?? '',
        country_destination: c.country_destination ?? '',
        incoterm: c.incoterm,
        currency: c.currency,
        total_value: c.total_value,
        port_origin: c.port_origin ?? '',
        port_destination: c.port_destination ?? '',
        contract_date: parseIsoDate(String(c.contract_date ?? '') || null) ?? new Date(),
        shipment_date: parseIsoDate(String(c.shipment_date ?? '') || null),
        freight_cost: k.freight_cost ?? 0,
        insurance_cost: k.insurance_cost ?? 0,
        handling_cost: k.handling_cost ?? 0,
        template_id: c.template_id ?? ''
      });
    }
    this.form.get('customer_id')!.valueChanges.subscribe(() => this.sugerirPais());
  }

  /** País do importador vem do cadastro; usado como destino quando vazio. */
  private sugerirPais(): void {
    const bruto = this.importadoresCadastro.find((i) => i.id === this.form.get('customer_id')?.value)?.country;
    const pais = bruto ? this.paises.find((o) => o.value === bruto || o.codigo === bruto)?.value ?? bruto : null;
    if (pais && !this.form.get('country_destination')?.value) {
      this.form.patchValue({ country_destination: pais, importer_country: pais });
    }
  }

  /** Resumo dos custos informados (o backend recalcula e grava). */
  public get resumoCustos(): { total: number; liquido: number; margem: number } {
    const v = this.form.getRawValue();
    const total = (Number(v.freight_cost) || 0) + (Number(v.insurance_cost) || 0) + (Number(v.handling_cost) || 0);
    const valor = Number(v.total_value) || 0;
    return { total, liquido: valor - total, margem: valor ? Math.round(((valor - total) / valor) * 10000) / 100 : 0 };
  }

  public saveContract(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const payload: Partial<Contract> & Record<string, unknown> = {
      contract_number: v.contract_number || undefined,
      status: v.status,
      exporter_id: v.exporter_id,
      customer_id: v.customer_id,
      importer_name: this.importadores.find((i) => i.value === v.customer_id)?.nome ?? '',
      importer_country: v.importer_country || v.country_destination,
      country_destination: v.country_destination,
      incoterm: v.incoterm,
      currency: v.currency,
      total_value: Number(v.total_value),
      port_origin: v.port_origin || undefined,
      port_destination: v.port_destination || undefined,
      contract_date: toIsoDate(v.contract_date) ?? undefined,
      shipment_date: toIsoDate(v.shipment_date),
      template_id: v.template_id || null,
      calculated_costs: {
        freight_cost: Number(v.freight_cost) || 0,
        insurance_cost: Number(v.insurance_cost) || 0,
        handling_cost: Number(v.handling_cost) || 0
      },
      version: this.isEditMode ? this.contract?.version : undefined
    };
    this.isLoading = true;
    this.erro = null;
    const req = this.isEditMode
      ? this.contratos.updateContract(this.contract!.contract_id!, payload)
      : this.contratos.createContract(payload);
    req.subscribe({
      next: (r) => {
        this.isLoading = false;
        this.snackBar.open(this.isEditMode ? 'Contrato atualizado.' : `Contrato ${r.contract_number} criado.`, 'Fechar', {
          duration: 3000
        });
        this.dialogRef.close(r);
      },
      error: (e: Error) => {
        this.isLoading = false;
        const msgs = aplicarErrosCampos(this.form, e, ROTULOS);
        this.erro = msgs.length ? msgs.join(' · ') : e.message;
      }
    });
  }

  public formatCurrency(value: number, currency: string): string {
    return new Intl.NumberFormat('pt-BR', {
      style: 'currency',
      currency: /^[A-Z]{3}$/.test(currency || '') ? currency : 'USD',
      minimumFractionDigits: 2
    }).format(value || 0);
  }
}
