import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatChipsModule } from '@angular/material/chips';
import { forkJoin, of } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { InstrumentType } from '../../../../types/trade-finance';
import { InstrumentoTf, TradeFinanceHttpService } from '../../../services/finance/trade-finance-http.service';
import { ReferenciasHttpService } from '../../../services/referencias/referencias-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { AplicacaoIa, PreencherComIaComponent } from '../../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import { parseIsoDate, toIsoDate } from '../../../shared/date/date-utils';
import { aplicarErrosCampos } from '../../../services/http-erro';

export interface InstrumentoTfDialogData {
  tipo?: InstrumentType;
  instrumento?: InstrumentoTf;
}

const TITULOS: Record<InstrumentType, string> = {
  LC: 'Carta de Crédito',
  COBRANCA_DOCUMENTARIA: 'Cobrança Documentária',
  GARANTIA_BANCARIA: 'Garantia Bancária',
  SBLC: 'Standby Letter of Credit',
  AVAL: 'Aval Bancário'
};

const ROTULOS: Record<string, string> = {
  instrumentNumber: 'Número', type: 'Tipo', bank: 'Banco emissor', advisingBank: 'Banco avisador',
  confirmingBank: 'Banco confirmador', legalEntityId: 'Beneficiário', customerId: 'Ordenante', value: 'Valor',
  currency: 'Moeda', issueDate: 'Emissão', expiryDate: 'Vencimento', incoterm: 'Incoterm', portOfLoading: 'Porto de embarque',
  portOfDischarge: 'Porto de descarga', partialShipment: 'Embarque parcial', transhipment: 'Transbordo',
  documentsRequired: 'Documentos exigidos', description: 'Mercadorias', contractId: 'Contrato'
};

/** Cadastro/edição de instrumento de Trade Finance, com Preencher com IA (texto ou MT700/PDF digitalizado). */
@Component({
  selector: 'app-instrumento-tf-dialog',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatDialogModule, MatFormFieldModule, MatInputModule, MatSelectModule, MatButtonModule,
    MatIconModule, MatDatepickerModule, MatSlideToggleModule, MatAutocompleteModule, MatChipsModule, RefAutocompleteComponent,
    PreencherComIaComponent
  ],
  providers: [...PT_BR_DATE_PROVIDERS],
  templateUrl: './instrumento-tf-dialog.component.html'
})
export class InstrumentoTfDialogComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly ref = inject(MatDialogRef<InstrumentoTfDialogComponent>);
  private readonly service = inject(TradeFinanceHttpService);
  private readonly referencias = inject(ReferenciasHttpService);
  readonly data: InstrumentoTfDialogData = inject(MAT_DIALOG_DATA, { optional: true }) ?? {};
  readonly rotulos = ROTULOS;
  readonly titulos = TITULOS;
  readonly tipos = Object.keys(TITULOS) as InstrumentType[];

  empresas: RefOption[] = [];
  clientes: RefOption[] = [];
  contratos: RefOption[] = [];
  portosOrigem: RefOption[] = [];
  portosDestino: RefOption[] = [];
  moedas: string[] = ['USD', 'EUR', 'BRL', 'CNY', 'GBP', 'JPY'];
  incoterms: RefOption[] = [];
  bancos: string[] = [];
  documentos: string[] = [];
  salvando = false;
  erro: string | null = null;
  avisoIa: string | null = null;

  readonly iaTexto = (t: string) => this.service.iaTexto(t);
  readonly iaDocumento = (f: File) => this.service.iaDocumento(f);

  readonly form = this.fb.group({
    instrumentNumber: ['', [Validators.required, Validators.minLength(3), Validators.maxLength(60)]],
    type: [(this.data.tipo ?? 'LC') as InstrumentType, Validators.required],
    bank: ['', Validators.required],
    advisingBank: [''],
    confirmingBank: [''],
    legalEntityId: ['', Validators.required],
    customerId: ['', Validators.required],
    value: [null as number | null, [Validators.required, Validators.min(0.01)]],
    currency: ['USD', Validators.required],
    issueDate: [new Date() as Date | null, Validators.required],
    expiryDate: [null as Date | null, Validators.required],
    contractId: [''],
    incoterm: [''],
    portOfLoading: [''],
    portOfDischarge: [''],
    partialShipment: [false],
    transhipment: [false],
    description: [''],
    novoDocumento: ['']
  });

  get titulo(): string {
    const t = this.form.value.type as InstrumentType;
    return (this.data.instrumento ? 'Editar ' : 'Nova ') + (TITULOS[t] ?? 'operação');
  }

  ngOnInit(): void {
    const seguro = <T>(o: import('rxjs').Observable<T>, v: T) => o.pipe(catchError(() => of(v)));
    forkJoin({
      op: seguro(this.service.opcoes(), null),
      origem: seguro(this.referencias.portos('ORIGEM'), [] as RefOption[]),
      destino: seguro(this.referencias.portos('DESTINO'), [] as RefOption[]),
      inc: seguro(this.referencias.incoterms(), [] as RefOption[])
    }).subscribe((r) => {
      if (r.op) {
        this.empresas = r.op.empresas.map((x) => ({ value: x.id, nome: x.nome, codigo: x.extra }));
        this.clientes = r.op.clientes.map((x) => ({ value: x.id, nome: x.nome, codigo: x.extra }));
        this.contratos = r.op.contratos.map((x) => ({ value: x.id, nome: x.nome, codigo: x.extra }));
        this.bancos = r.op.bancos;
        this.moedas = r.op.moedas;
        if (!this.data.instrumento && this.empresas.length === 1) {
          this.form.patchValue({ legalEntityId: this.empresas[0].value });
        }
      }
      this.portosOrigem = r.origem;
      this.portosDestino = r.destino;
      this.incoterms = r.inc;
    });
    const i = this.data.instrumento;
    if (i) {
      this.documentos = [...(i.documentsRequired ?? [])];
      this.form.patchValue({
        instrumentNumber: i.instrumentNumber, type: i.type, bank: i.bank, advisingBank: i.advisingBank ?? '',
        confirmingBank: i.confirmingBank ?? '', legalEntityId: i.legalEntityId ?? '', customerId: i.customerId ?? '',
        value: i.value, currency: i.currency, issueDate: parseIsoDate(String(i.issueDate)), expiryDate: parseIsoDate(String(i.expiryDate)),
        contractId: i.contractId ?? '', incoterm: i.incoterm ?? '', portOfLoading: i.portOfLoading ?? '',
        portOfDischarge: i.portOfDischarge ?? '', partialShipment: i.partialShipment, transhipment: i.transhipment,
        description: i.description ?? ''
      });
    }
  }

  bancosFiltrados(campo: 'bank' | 'advisingBank' | 'confirmingBank'): string[] {
    const q = String(this.form.get(campo)?.value ?? '').toLowerCase();
    return this.bancos.filter((b) => b.toLowerCase().includes(q)).slice(0, 20);
  }

  addDocumento(): void {
    const d = String(this.form.value.novoDocumento ?? '').trim();
    if (d && !this.documentos.includes(d)) this.documentos = [...this.documentos, d];
    this.form.patchValue({ novoDocumento: '' });
  }

  removeDocumento(d: string): void {
    this.documentos = this.documentos.filter((x) => x !== d);
  }

  aplicarIa(a: AplicacaoIa): void {
    for (const s of a.sugestoes) {
      if (!s.value) continue;
      if (s.field === 'issueDate' || s.field === 'expiryDate') {
        this.form.patchValue({ [s.field]: parseIsoDate(s.value) });
      } else if (s.field === 'partialShipment' || s.field === 'transhipment') {
        this.form.patchValue({ [s.field]: s.value === 'true' });
      } else if (s.field === 'documentsRequired') {
        const novos = s.value.split(/[;\n]/).map((x) => x.trim()).filter(Boolean);
        this.documentos = [...new Set([...this.documentos, ...novos])];
      } else if (s.field === 'value') {
        this.form.patchValue({ value: Number(s.value) });
      } else if (s.field === 'portOfLoading' || s.field === 'portOfDischarge') {
        const lista = s.field === 'portOfLoading' ? this.portosOrigem : this.portosDestino;
        const v = s.value.toLowerCase();
        const p = lista.find((o) => o.value.toLowerCase() === v || o.nome.toLowerCase().includes(v));
        this.form.patchValue({ [s.field]: p ? p.value : '' });
      } else if (this.form.get(s.field)) {
        this.form.get(s.field)!.setValue(s.value);
      }
    }
    this.avisoIa = 'Campos sugeridos pela IA aplicados. Revise antes de salvar.';
  }

  salvar(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.salvando = true;
    this.erro = null;
    this.service
      .salvar(this.data.instrumento?.id ?? null, {
        instrumentNumber: v.instrumentNumber!, type: v.type!, bank: v.bank!, advisingBank: v.advisingBank || null,
        confirmingBank: v.confirmingBank || null, legalEntityId: v.legalEntityId!, customerId: v.customerId!, value: Number(v.value),
        currency: v.currency!, issueDate: toIsoDate(v.issueDate)!, expiryDate: toIsoDate(v.expiryDate)!, contractId: v.contractId || null,
        incoterm: v.incoterm || null, portOfLoading: v.portOfLoading || null, portOfDischarge: v.portOfDischarge || null,
        partialShipment: !!v.partialShipment, transhipment: !!v.transhipment, documentsRequired: this.documentos,
        description: v.description || null, version: this.data.instrumento?.version
      })
      .subscribe({
        next: (r) => this.ref.close(r),
        error: (e: Error) => {
          this.salvando = false;
          const msgs = aplicarErrosCampos(this.form, e, ROTULOS);
          this.erro = msgs.length ? msgs.join(' · ') : e.message;
        }
      });
  }
}
