import { ChangeDetectorRef, Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import {
  AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators
} from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { forkJoin, of, catchError, OperatorFunction } from 'rxjs';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatProgressBarModule } from '@angular/material/progress-bar';

import { CERTIFICADOS_SERVICE } from '../../../../services/certificados/certificados-service.token';
import { ReferenciasHttpService } from '../../../../services/referencias/referencias-http.service';
import { ProdutoHttpService } from '../../../../services/produto/produto-http.service';
import { ImportadorHttpService } from '../../../../services/importador/importador-http.service';
import { EXPORTACAO_SERVICE } from '../../../../services/exportacao/exportacao-service.token';
import { DUE_SERVICE } from '../../../../services/due/due-service.token';
import { apiErrorMessage } from '../../../../services/finance/finance-utils';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import {
  CertificadoExportacao, CertificadoOptions, CertificadoTipo, CertificadoWriteRequest
} from '../../../../../types/certificados-exportacao';
import { isoDate, parseIso } from '../certificados-utils';

export interface CertificadoFormDialogData {
  /** Ausente = novo certificado. */
  certificado?: CertificadoExportacao;
  options: CertificadoOptions | null;
}

/** Emissão deve ser menor ou igual à validade. */
function datasValidator(group: AbstractControl): ValidationErrors | null {
  const issue = group.get('issueDate')?.value as Date | null;
  const expiry = group.get('expiryDate')?.value as Date | null;
  if (issue instanceof Date && expiry instanceof Date && issue.getTime() > expiry.getTime()) {
    return { datasInvertidas: true };
  }
  return null;
}

@Component({
  selector: 'app-certificado-form-dialog',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatIconModule, MatFormFieldModule,
    MatInputModule, MatSelectModule, MatDatepickerModule, MatProgressBarModule, RefAutocompleteComponent
  ],
  providers: PT_BR_DATE_PROVIDERS,
  template: `
    <h2 mat-dialog-title>{{ editing ? 'Editar Certificado' : 'Novo Certificado' }}</h2>
    <mat-progress-bar *ngIf="loading || saving" mode="indeterminate"></mat-progress-bar>
    <mat-dialog-content class="form-body">
      <div class="error-banner" *ngIf="error">
        <mat-icon>error_outline</mat-icon>
        <span>{{ error }}</span>
        <button mat-button type="button" *ngIf="conflict" (click)="reload()">Recarregar</button>
      </div>

      <form [formGroup]="form" (ngSubmit)="save()">
        <h3 class="group-title">Identificação</h3>
        <div class="grid">
          <mat-form-field appearance="outline">
            <mat-label>Nº do Certificado</mat-label>
            <input matInput formControlName="certificateNumber" maxlength="60"
                   placeholder="Em branco = gerado automaticamente">
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Tipo</mat-label>
            <mat-select formControlName="tipo" required>
              <mat-option *ngFor="let t of options?.tipos ?? []" [value]="t.value">{{ t.label }}</mat-option>
            </mat-select>
            <mat-error>Informe o tipo</mat-error>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Órgão Emissor</mat-label>
            <mat-select formControlName="issuingAuthority">
              <mat-option [value]="''">Não informado</mat-option>
              <mat-option *ngFor="let o of options?.orgaos ?? []" [value]="o.value">{{ o.label }}</mat-option>
            </mat-select>
          </mat-form-field>
        </div>

        <h3 class="group-title">Produto e destino</h3>
        <div class="grid">
          <app-ref-autocomplete label="Produto" formControlName="productId" [options]="produtos"
                                [loading]="loading" placeholder="Buscar produto..."></app-ref-autocomplete>
          <mat-form-field appearance="outline">
            <mat-label>NCM</mat-label>
            <input matInput [value]="ncm" readonly>
          </mat-form-field>
          <app-ref-autocomplete label="País de destino" formControlName="destinationCountry" [options]="paises"
                                [loading]="loading" placeholder="Buscar país..."></app-ref-autocomplete>
        </div>

        <h3 class="group-title">Partes</h3>
        <div class="grid">
          <app-ref-autocomplete label="Importador" formControlName="importerId" [options]="importadores"
                                [loading]="loading" placeholder="Buscar importador..."></app-ref-autocomplete>
        </div>

        <h3 class="group-title">Vínculos</h3>
        <div class="grid">
          <app-ref-autocomplete label="Exportação" formControlName="exportId" [options]="exportacoes"
                                [loading]="loading" placeholder="Buscar exportação..."></app-ref-autocomplete>
          <app-ref-autocomplete label="DU-E" formControlName="dueId" [options]="dues"
                                [loading]="loading" placeholder="Buscar DU-E..."></app-ref-autocomplete>
          <mat-form-field appearance="outline">
            <mat-label>Lote</mat-label>
            <input matInput formControlName="lotNumber" maxlength="60">
          </mat-form-field>
        </div>

        <h3 class="group-title">Datas</h3>
        <div class="grid">
          <mat-form-field appearance="outline">
            <mat-label>Data de Emissão</mat-label>
            <input matInput [matDatepicker]="issuePicker" formControlName="issueDate" placeholder="dd/mm/aaaa"
                   (click)="issuePicker.open()">
            <mat-datepicker-toggle matIconSuffix [for]="issuePicker"></mat-datepicker-toggle>
            <mat-datepicker #issuePicker></mat-datepicker>
            <mat-error>Data inválida</mat-error>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Data de Validade</mat-label>
            <input matInput [matDatepicker]="expiryPicker" formControlName="expiryDate" placeholder="dd/mm/aaaa"
                   (click)="expiryPicker.open()">
            <mat-datepicker-toggle matIconSuffix [for]="expiryPicker"></mat-datepicker-toggle>
            <mat-datepicker #expiryPicker></mat-datepicker>
            <mat-error>Data inválida</mat-error>
          </mat-form-field>
        </div>
        <div class="field-error" *ngIf="form.hasError('datasInvertidas')">
          A data de emissão deve ser anterior ou igual à validade.
        </div>

        <mat-form-field appearance="outline" class="full">
          <mat-label>Observações</mat-label>
          <textarea matInput rows="3" formControlName="notes" maxlength="2000"></textarea>
        </mat-form-field>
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
    .form-body { min-width: min(900px, 90vw); padding-top: 8px; }
    .group-title { margin: 8px 0 4px; font-size: 14px; font-weight: 600; color: #1565c0; }
    .grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 0 16px; }
    .full { width: 100%; }
    mat-form-field { width: 100%; }
    .error-banner { display: flex; align-items: center; gap: 8px; padding: 8px 12px; margin-bottom: 8px;
      background: #fdecea; color: #b71c1c; border-radius: 4px; }
    .field-error { color: #b71c1c; font-size: 12px; margin: -8px 0 8px; }
    @media (max-width: 1000px) { .grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
    @media (max-width: 640px) { .grid { grid-template-columns: 1fr; } }
  `]
})
export class CertificadoFormDialogComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly svc = inject(CERTIFICADOS_SERVICE);
  private readonly refs = inject(ReferenciasHttpService);
  private readonly produtoSvc = inject(ProdutoHttpService);
  private readonly importadorSvc = inject(ImportadorHttpService);
  private readonly exportacaoSvc = inject(EXPORTACAO_SERVICE);
  private readonly dueSvc = inject(DUE_SERVICE);
  readonly dialogRef = inject(MatDialogRef<CertificadoFormDialogComponent, CertificadoExportacao>);
  private readonly data = inject<CertificadoFormDialogData>(MAT_DIALOG_DATA);

  options: CertificadoOptions | null = this.data.options;
  cert: CertificadoExportacao | undefined = this.data.certificado;
  editing = !!this.data.certificado;

  produtos: RefOption[] = [];
  paises: RefOption[] = [];
  importadores: RefOption[] = [];
  exportacoes: RefOption[] = [];
  dues: RefOption[] = [];
  private ncmPorProduto = new Map<string, string>();

  loading = true;
  saving = false;
  error = '';
  conflict = false;

  form = this.fb.group({
    certificateNumber: [''],
    tipo: ['' as CertificadoTipo | '', Validators.required],
    issuingAuthority: [''],
    productId: [''],
    destinationCountry: [''],
    importerId: [''],
    exportId: [''],
    dueId: [''],
    lotNumber: [''],
    issueDate: [null as Date | null],
    expiryDate: [null as Date | null],
    notes: ['']
  }, { validators: datasValidator });

  get ncm(): string {
    return this.ncmPorProduto.get(this.form.controls.productId.value ?? '') ?? this.cert?.ncm ?? '';
  }

  ngOnInit(): void {
    if (this.cert) this.patch(this.cert);
    this.form.controls.productId.valueChanges.subscribe(() => this.cdr.markForCheck());
    const safe = (label: string): OperatorFunction<any, any[]> => catchError((err) => {
      this.error = apiErrorMessage(err, `Não foi possível carregar ${label}.`);
      return of([] as any[]);
    });
    forkJoin({
      produtos: this.produtoSvc.listar().pipe(safe('os produtos')),
      paises: this.refs.paises().pipe(safe('os países')),
      importadores: this.importadorSvc.listar().pipe(safe('os importadores')),
      exportacoes: this.exportacaoSvc.getExportacoes().pipe(safe('as exportações')),
      dues: this.dueSvc.listar().pipe(safe('as DU-E'))
    }).subscribe((r: { produtos: any[]; paises: RefOption[]; importadores: any[]; exportacoes: any[]; dues: any[] }) => {
      this.ncmPorProduto = new Map(r.produtos.map((p: any) => [p.id, p.ncm ?? '']));
      this.produtos = r.produtos.filter((p: any) => !!p.name).map((p: any) => ({ value: p.id, nome: p.name, codigo: p.ncm }));
      this.paises = r.paises.filter((p) => !!p.codigo).map((p) => ({ value: p.codigo as string, nome: p.nome, codigo: p.codigo }));
      this.importadores = r.importadores.filter((i: any) => !!i.name)
        .map((i: any) => ({ value: i.id, nome: i.name, codigo: i.document ?? null }));
      this.exportacoes = r.exportacoes.map((e: any) => ({
        value: e.export_id, nome: e.export_number || e.export_id, codigo: e.importer_name || null
      }));
      this.dues = r.dues.map((d: any) => ({ value: d.id, nome: d.dueNumber, codigo: d.numeroOficial ?? null }));
      this.loading = false;
      this.cdr.markForCheck();
    });
  }

  private patch(c: CertificadoExportacao): void {
    this.cert = c;
    this.form.reset({
      certificateNumber: c.certificateNumber ?? '',
      tipo: c.tipo,
      issuingAuthority: c.issuingAuthority ?? '',
      productId: c.productId ?? '',
      destinationCountry: c.destinationCountry ?? '',
      importerId: c.importerId ?? '',
      exportId: c.exportId ?? '',
      dueId: c.dueId ?? '',
      lotNumber: c.lotNumber ?? '',
      issueDate: parseIso(c.issueDate),
      expiryDate: parseIso(c.expiryDate),
      notes: c.notes ?? ''
    });
  }

  reload(): void {
    if (!this.cert) return;
    this.error = '';
    this.conflict = false;
    this.loading = true;
    this.svc.obter(this.cert.id).subscribe({
      next: (c) => { this.patch(c); this.loading = false; this.cdr.markForCheck(); },
      error: (err) => { this.error = apiErrorMessage(err, 'Erro ao recarregar o certificado.'); this.loading = false; }
    });
  }

  save(): void {
    if (this.form.invalid || this.saving) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const nn = (s: string | null | undefined) => (s && s.trim() !== '' ? s.trim() : null);
    const body: CertificadoWriteRequest = {
      certificateNumber: nn(v.certificateNumber),
      tipo: v.tipo as CertificadoTipo,
      issuingAuthority: nn(v.issuingAuthority),
      productId: nn(v.productId),
      destinationCountry: nn(v.destinationCountry),
      importerId: nn(v.importerId),
      exportId: nn(v.exportId),
      dueId: nn(v.dueId),
      lotNumber: nn(v.lotNumber),
      issueDate: isoDate(v.issueDate) ?? null,
      expiryDate: isoDate(v.expiryDate) ?? null,
      notes: nn(v.notes)
    };
    this.saving = true;
    this.error = '';
    this.conflict = false;
    const req$ = this.cert
      ? this.svc.atualizar(this.cert.id, { ...body, version: this.cert.version })
      : this.svc.criar(body);
    req$.subscribe({
      next: (c) => { this.saving = false; this.dialogRef.close(c); },
      error: (err: HttpErrorResponse) => {
        this.saving = false;
        this.conflict = err?.status === 409;
        this.error = this.conflict
          ? 'Este certificado foi alterado por outra pessoa. Recarregue para ver a versão atual.'
          : apiErrorMessage(err, 'Erro ao salvar o certificado.');
        this.cdr.markForCheck();
      }
    });
  }
}
