import { Component, OnDestroy, OnInit, inject } from '@angular/core';
import { FormArray, FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTabsModule } from '@angular/material/tabs';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { Subject, takeUntil } from 'rxjs';

import { RE_SERVICE } from '../../../../services/re/re-service.token';
import { REFERENCIAS_SERVICE } from '../../../../services/referencias/referencias-service.token';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { apiErrorMessage } from '../../../../services/finance/finance-utils';
import { cnpjValidator } from '../../../../shared/validators/br-document.validators';
import { InputMaskDirective } from '../../../../shared/directives/input-mask.directive';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { RefSelectComponent } from '../../../../shared/components/ref-autocomplete/ref-select.component';
import { REImportResult, REWriteRequest } from '../../../../../types/registro-exportacao';
import { saveBlob } from '../../due/due-utils';

export const RE_MAX_UPLOAD_BYTES = 15 * 1024 * 1024;
export const RE_ALLOWED_EXTENSIONS = ['csv', 'xlsx', 'json', 'pdf', 'png', 'jpg', 'jpeg'];

/** Valida extensão e tamanho do arquivo de importação; devolve a mensagem de erro ou null. */
export function validateReUpload(file: { name: string; size: number }): string | null {
  const ext = file.name.split('.').pop()?.toLowerCase() ?? '';
  if (!RE_ALLOWED_EXTENSIONS.includes(ext)) {
    return 'Tipo de arquivo não permitido. Envie CSV, XLSX, JSON, PDF, PNG ou JPEG.';
  }
  if (file.size > RE_MAX_UPLOAD_BYTES) return 'Arquivo maior que 15 MB.';
  return null;
}

@Component({
  selector: 'app-re-import-dialog',
  standalone: true,
  imports: [
    ReactiveFormsModule, MatDialogModule, MatButtonModule, MatIconModule, MatTabsModule, MatFormFieldModule,
    MatInputModule, MatProgressBarModule, MatSnackBarModule, InputMaskDirective, RefAutocompleteComponent,
    RefSelectComponent
  ],
  templateUrl: './re-import-dialog.component.html',
  styleUrls: ['./re-import-dialog.component.scss']
})
export class ReImportDialogComponent implements OnInit, OnDestroy {
  private readonly svc = inject(RE_SERVICE);
  private readonly refs = inject(REFERENCIAS_SERVICE);
  private readonly fb = inject(FormBuilder);
  private readonly snack = inject(MatSnackBar);
  private readonly dialogRef = inject(MatDialogRef<ReImportDialogComponent, string | undefined>);
  private readonly destroy$ = new Subject<void>();

  /** Houve RE criado: a tela de lista deve recarregar. */
  changed = false;

  uploading = false;
  downloadingModelo = false;
  fileName = '';
  uploadError = '';
  result: REImportResult | null = null;

  saving = false;
  saveError = '';
  loadingRefs = true;
  paises: RefOption[] = [];
  portos: RefOption[] = [];
  clientes: RefOption[] = [];
  produtos: RefOption[] = [];
  incoterms: RefOption[] = [];
  modais: RefOption[] = [];
  moedas: RefOption[] = [];
  unidades: RefOption[] = [];

  form: FormGroup = this.fb.group({
    reNumber: [''],
    originalDate: [''],
    operationNature: [''],
    exporterName: ['', Validators.required],
    exporterCnpj: ['', [Validators.required, cnpjValidator()]],
    clientName: ['', Validators.required],
    destinationCountry: ['', Validators.required],
    portOrigin: ['', Validators.required],
    incoterm: ['', Validators.required],
    transportMode: ['', Validators.required],
    currency: ['', Validators.required],
    totalValue: [null as number | null, [Validators.required, Validators.min(0.01)]],
    itens: this.fb.array([this.newItem()])
  });

  get itens(): FormArray { return this.form.get('itens') as FormArray; }

  ngOnInit(): void {
    const load = <T>(obs: import('rxjs').Observable<T>, apply: (v: T) => void) =>
      obs.pipe(takeUntil(this.destroy$)).subscribe({
        next: apply,
        error: (err) => this.snack.open(apiErrorMessage(err, 'Erro ao carregar cadastros de referência'), 'Fechar', { duration: 5000 })
      });
    load(this.refs.paises(), (v) => (this.paises = v));
    load(this.refs.portos('ORIGEM'), (v) => (this.portos = v));
    load(this.refs.importadores(), (v) => (this.clientes = v));
    load(this.refs.produtos(), (v) => (this.produtos = v));
    load(this.refs.incoterms(), (v) => (this.incoterms = v));
    load(this.refs.modais(), (v) => (this.modais = v));
    load(this.refs.moedas(), (v) => (this.moedas = v));
    load(this.refs.unidades(), (v) => { this.unidades = v; this.loadingRefs = false; });
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  private newItem(): FormGroup {
    return this.fb.group({
      productName: ['', Validators.required],
      ncm: ['', [Validators.required, Validators.pattern(/^\d{8}$/)]],
      quantity: [null as number | null, [Validators.required, Validators.min(0.001)]],
      unit: ['', Validators.required],
      value: [null as number | null, [Validators.required, Validators.min(0)]],
      netWeightKg: [0, Validators.min(0)],
      grossWeightKg: [0, Validators.min(0)],
      lot: ['']
    });
  }

  addItem(): void { this.itens.push(this.newItem()); }
  removeItem(i: number): void { if (this.itens.length > 1) this.itens.removeAt(i); }

  // ---------- Upload ----------

  onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    this.uploadError = '';
    this.result = null;
    const invalid = validateReUpload(file);
    if (invalid) {
      this.uploadError = invalid;
      return;
    }
    this.fileName = file.name;
    this.uploading = true;
    this.svc.importar(file).pipe(takeUntil(this.destroy$)).subscribe({
      next: (res) => {
        this.uploading = false;
        this.result = { importados: res?.importados ?? [], erros: res?.erros ?? [] };
        if (this.result.importados.length) this.changed = true;
      },
      error: (err) => {
        this.uploading = false;
        this.uploadError = apiErrorMessage(err, 'Erro ao importar o arquivo');
      }
    });
  }

  downloadModelo(): void {
    this.downloadingModelo = true;
    this.svc.modeloCsv().pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => { this.downloadingModelo = false; saveBlob(d.blob, d.filename); },
      error: (err) => {
        this.downloadingModelo = false;
        this.uploadError = apiErrorMessage(err, 'Erro ao baixar o modelo CSV');
      }
    });
  }

  // ---------- Cadastro manual ----------

  saveManual(): void {
    this.saveError = '';
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      this.saveError = 'Preencha os campos obrigatórios destacados.';
      return;
    }
    const v = this.form.getRawValue();
    const body: REWriteRequest = {
      reNumber: v.reNumber?.trim() || undefined,
      originalDate: v.originalDate || null,
      operationNature: v.operationNature?.trim() || undefined,
      exporterName: v.exporterName.trim(),
      exporterCnpj: v.exporterCnpj,
      clientName: v.clientName,
      destinationCountry: v.destinationCountry,
      portOrigin: v.portOrigin,
      incoterm: v.incoterm,
      transportMode: v.transportMode,
      currency: v.currency,
      totalValue: Number(v.totalValue),
      itens: v.itens.map((i: Record<string, unknown>) => ({
        productName: i['productName'] as string,
        ncm: i['ncm'] as string,
        quantity: Number(i['quantity']),
        unit: i['unit'] as string,
        value: Number(i['value']),
        netWeightKg: Number(i['netWeightKg']) || 0,
        grossWeightKg: Number(i['grossWeightKg']) || 0,
        lot: (i['lot'] as string) || null
      }))
    };
    this.saving = true;
    this.svc.criar(body).pipe(takeUntil(this.destroy$)).subscribe({
      next: (re) => {
        this.saving = false;
        this.changed = true;
        this.snack.open(`RE ${re.reNumber} cadastrado`, 'Fechar', { duration: 3000 });
        this.dialogRef.close('refresh');
      },
      error: (err) => {
        this.saving = false;
        this.saveError = apiErrorMessage(err, 'Erro ao cadastrar o RE');
      }
    });
  }

  close(): void {
    this.dialogRef.close(this.changed ? 'refresh' : undefined);
  }
}
