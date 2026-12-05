import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTabsModule } from '@angular/material/tabs';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Observable } from 'rxjs';

import { LicencasHttpService, mensagemErroLicenca } from '../../../../services/compliance/licencas-http.service';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { parseIsoDate, toIsoDate } from '../../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import { LicencaDetalhe, LicencaEntrada, LicencaTipo } from '../../../../../types/licencas';

export interface LicencaDialogData {
  /** Presente na edição (usa `version` para o controle otimista); ausente na criação. */
  licenca?: LicencaDetalhe;
}

export const LICENCA_TIPO_OPCOES: { value: LicencaTipo; label: string }[] = [
  { value: 'EXPORTACAO', label: 'Exportação' },
  { value: 'REGISTRO_ESPECIAL', label: 'Registro Especial' },
  { value: 'SANITARIA', label: 'Sanitária' },
  { value: 'FITOSSANITARIA', label: 'Fitossanitária' },
  { value: 'AMBIENTAL', label: 'Ambiental' },
  { value: 'PRODUTOS_CONTROLADOS', label: 'Produtos Controlados' },
  { value: 'OUTRAS', label: 'Outras' },
];

type CampoErro = { field?: string; message?: string };

/**
 * Nova Licença / edição. Salva sozinho (POST ou PUT com `version`) e fecha com o `LicencaDetalhe`
 * (truthy). O número da licença é gerado pelo servidor.
 */
@Component({
  selector: 'app-licenca-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatIconModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatTabsModule,
    MatDatepickerModule,
    MatProgressBarModule,
    RefAutocompleteComponent,
  ],
  providers: PT_BR_DATE_PROVIDERS,
  templateUrl: './licenca-dialog.component.html',
  styleUrls: ['./licenca-dialog.component.scss'],
})
export class LicencaDialogComponent implements OnInit {
  private readonly dialogRef = inject<MatDialogRef<LicencaDialogComponent, LicencaDetalhe>>(MatDialogRef);
  private readonly data = inject<LicencaDialogData | null>(MAT_DIALOG_DATA, { optional: true });
  private readonly svc = inject(LicencasHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly licenca = this.data?.licenca;
  readonly editando = !!this.licenca;
  readonly tipos = LICENCA_TIPO_OPCOES;

  readonly empresas = signal<RefOption[]>([]);
  readonly produtos = signal<RefOption[]>([]);
  readonly paises = signal<RefOption[]>([]);
  readonly orgaos = signal<RefOption[]>([]);
  readonly responsaveis = signal<RefOption[]>([]);
  readonly exportacoes = signal<RefOption[]>([]);
  readonly contratos = signal<RefOption[]>([]);

  readonly carregandoOpcoes = signal(true);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly errosCampos = signal<string[]>([]);
  readonly codigoProduto = signal<string>(this.licenca?.productCode ?? '');
  readonly travadoPelaExportacao = signal(false);

  readonly form = new FormGroup({
    officialNumber: new FormControl<string>('', { nonNullable: true, validators: [Validators.maxLength(60)] }),
    licenseType: new FormControl<LicencaTipo | ''>('', { nonNullable: true, validators: [Validators.required] }),
    companyId: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    productId: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    destinationCountryCode: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    regulatoryBodyId: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    issueDate: new FormControl<Date | null>(null, [Validators.required]),
    expiryDate: new FormControl<Date | null>(null, [Validators.required]),
    responsibleId: new FormControl<string>('', { nonNullable: true }),
    exportId: new FormControl<string>('', { nonNullable: true }),
    contractId: new FormControl<string>('', { nonNullable: true }),
    notes: new FormControl<string>('', { nonNullable: true, validators: [Validators.maxLength(2000)] }),
  });

  ngOnInit(): void {
    const l = this.licenca;
    if (l) {
      this.form.patchValue({
        officialNumber: l.officialNumber ?? '',
        licenseType: l.licenseType,
        companyId: l.companyId ?? '',
        productId: l.productId ?? '',
        destinationCountryCode: l.destinationCountryCode ?? '',
        regulatoryBodyId: l.regulatoryBodyId ?? '',
        issueDate: parseIsoDate(l.issueDate),
        expiryDate: parseIsoDate(l.expiryDate),
        responsibleId: l.responsibleId ?? '',
        exportId: l.exportId ?? '',
        contractId: l.contractId ?? '',
        notes: l.notes ?? '',
      });
    }

    this.form.controls.productId.valueChanges.pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((id) => this.atualizarCodigoProduto(id));
    this.form.controls.exportId.valueChanges.pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((id) => this.aoSelecionarExportacao(id));

    this.carregarOpcoes();
  }

  private carregarOpcoes(): void {
    const fontes: [Observable<RefOption[]>, (l: RefOption[]) => void][] = [
      [this.svc.empresas(), (l) => this.empresas.set(l)],
      [this.svc.produtos(), (l) => { this.produtos.set(l); this.atualizarCodigoProduto(this.form.controls.productId.value); }],
      [this.svc.paises(), (l) => this.paises.set(l)],
      [this.svc.orgaosReguladores(), (l) => this.orgaos.set(l)],
      [this.svc.responsaveis(), (l) => this.responsaveis.set(l)],
      [this.svc.exportacoes(), (l) => this.exportacoes.set(l)],
      [this.svc.contratos(), (l) => this.contratos.set(l)],
    ];
    let pendentes = fontes.length;
    const fim = () => { if (--pendentes === 0) this.carregandoOpcoes.set(false); };
    for (const [obs, aplicar] of fontes) {
      obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: (l) => { aplicar(l); fim(); },
        error: (e) => { this.erro.set(mensagemErroLicenca(e)); fim(); },
      });
    }
  }

  private atualizarCodigoProduto(id: string): void {
    const opt = this.produtos().find((p) => p.value === id);
    this.codigoProduto.set(opt?.codigo ?? (id && id === this.licenca?.productId ? this.licenca?.productCode ?? '' : ''));
  }

  /** Exportação vinculada: preenche e trava país e produto vindos da exportação; limpar o vínculo destrava. */
  private aoSelecionarExportacao(id: string): void {
    const { productId, destinationCountryCode } = this.form.controls;
    if (!id) {
      this.travadoPelaExportacao.set(false);
      productId.enable({ emitEvent: false });
      destinationCountryCode.enable({ emitEvent: false });
      return;
    }
    this.svc.exportacaoVinculo(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (v) => {
        if (this.form.controls.exportId.value !== id) return; // seleção mudou durante a consulta
        const pais = this.paises().find((p) => p.value === v.destinationCountry || p.nome === v.destinationCountry);
        if (pais) {
          destinationCountryCode.setValue(pais.value, { emitEvent: false });
          destinationCountryCode.disable({ emitEvent: false });
        }
        if (v.productId) {
          productId.setValue(v.productId, { emitEvent: false });
          productId.disable({ emitEvent: false });
          this.atualizarCodigoProduto(v.productId);
        }
        this.travadoPelaExportacao.set(!!pais || !!v.productId);
        this.erro.set(null);
      },
      error: (e) => this.erro.set(mensagemErroLicenca(e)),
    });
  }

  salvar(): void {
    if (this.salvando()) return;
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    const v = this.form.getRawValue();
    const req: LicencaEntrada = {
      officialNumber: v.officialNumber.trim() || undefined,
      licenseType: v.licenseType as LicencaTipo,
      companyId: v.companyId,
      productId: v.productId,
      destinationCountryCode: v.destinationCountryCode,
      regulatoryBodyId: v.regulatoryBodyId,
      issueDate: toIsoDate(v.issueDate) ?? '',
      expiryDate: toIsoDate(v.expiryDate) ?? '',
      responsibleId: v.responsibleId || undefined,
      exportId: v.exportId || undefined,
      contractId: v.contractId || undefined,
      notes: v.notes.trim() || undefined,
    };
    this.salvando.set(true);
    this.erro.set(null);
    this.errosCampos.set([]);
    const chamada = this.licenca
      ? this.svc.atualizar(this.licenca.id, { ...req, version: this.licenca.version })
      : this.svc.criar(req);
    chamada.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.salvando.set(false); this.dialogRef.close(l); },
      error: (e: Error & { status?: number; errors?: unknown }) => {
        this.salvando.set(false);
        this.aplicarErros(e);
      },
    });
  }

  /** 422/409: marca os campos indicados em `errors[{field,message}]` e mostra a mensagem geral. */
  private aplicarErros(e: Error & { status?: number; errors?: unknown }): void {
    const lista = Array.isArray(e.errors) ? (e.errors as CampoErro[]) : [];
    const resumo: string[] = [];
    for (const item of lista) {
      const msg = item?.message ?? '';
      const ctrl = item?.field ? this.form.get(item.field) : null;
      if (ctrl) {
        ctrl.setErrors({ servidor: msg });
        ctrl.markAsTouched();
      }
      if (msg) resumo.push(msg);
    }
    if (e.status === 409 && /oficial/i.test(e.message ?? '')) {
      this.form.controls.officialNumber.setErrors({ servidor: e.message });
      this.form.controls.officialNumber.markAsTouched();
    }
    this.errosCampos.set(resumo);
    this.erro.set(e.message || mensagemErroLicenca(e));
  }

  mensagemServidor(nome: string): string {
    return (this.form.get(nome)?.getError('servidor') as string | null) ?? 'Valor inválido.';
  }

  /** Aba com erro (para o rótulo). */
  get vinculacoesComErro(): boolean {
    const { exportId, contractId } = this.form.controls;
    return exportId.invalid || contractId.invalid;
  }

  fechar(): void {
    this.dialogRef.close();
  }
}
