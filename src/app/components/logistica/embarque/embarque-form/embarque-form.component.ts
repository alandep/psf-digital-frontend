import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { AbstractControl, FormArray, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable, catchError, forkJoin, of } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTabsModule } from '@angular/material/tabs';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';

import { LOGISTICS_SERVICE } from '../../../../services/logistics/logistics-service.token';
import { embarqueErrorMessage } from '../../../../services/logistics/logistics-http.service';
import { LogisticsRegistrosHttpService, NavioRegistro } from '../../../../services/logistics/logistics-registros-http.service';
import { ReferenciasHttpService } from '../../../../services/referencias/referencias-http.service';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { BILLS_OF_LADING_SERVICE } from '../../../../services/bills-of-lading/bills-of-lading-service.token';
import { AuthProfileService } from '../../../../../services/authProfileService';
import { HasPermissionDirective } from '../../../../directives/has-permission.directive';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { RefSelectComponent } from '../../../../shared/components/ref-autocomplete/ref-select.component';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import { isoToBrText } from '../../../../shared/date/date-utils';
import { Embarque, EmbarqueFinanceiroConvertido, ShipmentStatus } from '../../../../../types/embarque';
import { EmbarqueDocumentacaoTabComponent } from '../tabs/embarque-documentacao-tab.component';
import { EmbarqueIaTabComponent } from '../tabs/embarque-ia-tab.component';
import { EmbarqueAuditoriaTabComponent } from '../tabs/embarque-auditoria-tab.component';
import {
  MODAIS, STATUS_EMBARQUE_LABEL, STATUS_TRACKING_LABEL, TIPOS_CONTAINER, TIPOS_FRETE, TRANSICOES, UNIDADES,
  abaDoCampo, buildContainerGroup, buildEmbarqueForm, fieldPath, formatMoney, numOrNull, patchEmbarque,
  toEmbarqueInput, toRefOptions
} from './embarque-form.model';

type ErroApi = Error & {
  status?: number; code?: string; correlationId?: string;
  errors?: { field?: string; message?: string }[];
};

@Component({
  selector: 'app-embarque-form',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatButtonModule, MatIconModule, MatFormFieldModule, MatInputModule,
    MatSelectModule, MatTabsModule, MatProgressSpinnerModule, MatDatepickerModule, MatSnackBarModule,
    MatTooltipModule, HasPermissionDirective, RefAutocompleteComponent, RefSelectComponent,
    EmbarqueDocumentacaoTabComponent, EmbarqueIaTabComponent, EmbarqueAuditoriaTabComponent
  ],
  providers: PT_BR_DATE_PROVIDERS,
  templateUrl: './embarque-form.component.html',
  styleUrls: ['./embarque-form.component.scss']
})
export class EmbarqueFormComponent implements OnInit {
  private readonly svc = inject(LOGISTICS_SERVICE);
  private readonly registros = inject(LogisticsRegistrosHttpService);
  private readonly refs = inject(ReferenciasHttpService);
  private readonly bls = inject(BILLS_OF_LADING_SERVICE);
  private readonly auth = inject(AuthProfileService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  readonly form: FormGroup = buildEmbarqueForm();
  readonly unidades = UNIDADES;
  readonly modais = MODAIS;
  readonly tiposFrete = TIPOS_FRETE;
  readonly tiposContainer = TIPOS_CONTAINER;
  readonly statusLabel = STATUS_EMBARQUE_LABEL;
  readonly trackingLabel = STATUS_TRACKING_LABEL;

  embarqueId: string | null = null;
  embarque: Embarque | null = null;
  financeiroConvertido: EmbarqueFinanceiroConvertido | null = null;
  loading = false;
  saving = false;
  transicionando = false;
  selectedTab = 0;
  erroGeral = '';
  avisoOpcoes = '';

  contratos: RefOption[] = [];
  exportadores: RefOption[] = [];
  importadores: RefOption[] = [];
  commodities: RefOption[] = [];
  portos: RefOption[] = [];
  navios: RefOption[] = [];
  transportadoras: RefOption[] = [];
  billsOfLading: RefOption[] = [];
  incoterms: RefOption[] = [];
  moedas: RefOption[] = [];
  private naviosRegistro: NavioRegistro[] = [];

  get isEditing(): boolean { return !!this.embarqueId; }
  get containers(): FormArray<FormGroup> { return this.form.get('containers') as FormArray<FormGroup>; }
  /** Sem permissão de criar/editar a tela fica em leitura. */
  get somenteLeitura(): boolean {
    const tela = this.auth.routeToScreenId('logistica/embarque');
    return !this.auth.can(tela, this.isEditing ? 'edit' : 'create');
  }
  get statusEmbarque(): ShipmentStatus { return this.embarque?.shipmentStatus ?? 'PLANEJADO'; }
  get transicoesPermitidas(): ShipmentStatus[] { return this.isEditing ? TRANSICOES[this.statusEmbarque] : []; }
  get moedaAtual(): string { return this.form.get('currency')?.value || 'BRL'; }

  get custoTotal(): number {
    const f = (k: string) => numOrNull(this.form.get(k)?.value) ?? 0;
    return Math.round((f('freightCost') + f('insuranceCost') + f('portCharges')) * 100) / 100;
  }

  ngOnInit(): void {
    this.embarqueId = this.route.snapshot.paramMap.get('id');
    this.carregarOpcoes();
    if (this.embarqueId) this.carregar(this.embarqueId);
    if (this.somenteLeitura) this.form.disable({ emitEvent: false });
  }

  // --- Carga -----------------------------------------------------------------------------

  private carregarOpcoes(): void {
    const lista = <T>(o: Observable<T[]>) =>
      o.pipe(catchError((e) => { this.avisoOpcoes = 'Não foi possível carregar algumas listas: ' + embarqueErrorMessage(e); return of([] as T[]); }));
    forkJoin({
      contratos: lista(this.svc.opcoesContratos()),
      exportadores: lista(this.svc.opcoesExportadores()),
      importadores: lista(this.svc.opcoesImportadores()),
      commodities: lista(this.svc.opcoesCommodities()),
      portos: lista(this.svc.opcoesPortos()),
      navios: lista(this.svc.opcoesNavios()),
      registros: lista(this.registros.navios()),
      transportadoras: lista(this.svc.opcoesTransportadoras()),
      bls: lista(this.bls.listar()),
      incoterms: lista(this.refs.incoterms()),
      moedas: lista(this.refs.moedas())
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe((r) => {
      this.contratos = toRefOptions(r.contratos);
      this.exportadores = toRefOptions(r.exportadores);
      this.importadores = toRefOptions(r.importadores);
      this.commodities = toRefOptions(r.commodities);
      this.portos = toRefOptions(r.portos);
      this.navios = toRefOptions(r.navios);
      this.naviosRegistro = r.registros;
      this.transportadoras = toRefOptions(r.transportadoras);
      this.billsOfLading = r.bls.map((b) => ({ value: b.id, nome: b.blNumber }));
      this.incoterms = r.incoterms;
      this.moedas = r.moedas;
      const navio = this.form.get('vesselId')!.value as string;
      if (navio && !this.form.get('vesselImo')!.value) this.preencherImo(navio);
    });
    this.form.get('vesselId')!.valueChanges.pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((id: string) => this.preencherImo(id));
  }

  private preencherImo(vesselId: string): void {
    const n = this.naviosRegistro.find((x) => x.id === vesselId);
    this.form.get('vesselImo')!.setValue(n?.imo ?? '', { emitEvent: false });
  }

  private carregar(id: string): void {
    this.loading = true;
    this.svc.getEmbarqueById(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (e) => {
        this.embarque = e;
        patchEmbarque(this.form, e);
        if (e.vesselImo === undefined && e.vesselId) this.preencherImo(e.vesselId);
        if (this.somenteLeitura) this.form.disable({ emitEvent: false });
        this.loading = false;
        this.carregarFinanceiro(id);
      },
      error: (e) => { this.loading = false; this.erroGeral = embarqueErrorMessage(e); }
    });
  }

  private carregarFinanceiro(id: string): void {
    this.svc.getFinanceiro(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (f) => (this.financeiroConvertido = f),
      error: () => (this.financeiroConvertido = null)
    });
  }

  // --- Containers ------------------------------------------------------------------------

  adicionarContainer(): void {
    this.containers.push(buildContainerGroup());
    this.form.markAsDirty();
  }

  removerContainer(i: number): void {
    this.containers.removeAt(i);
    this.form.markAsDirty();
  }

  // --- Mensagens -------------------------------------------------------------------------

  ctrl(path: string): AbstractControl | null { return this.form.get(path); }

  mostrarErro(path: string): boolean {
    const c = this.form.get(path);
    return !!c && c.invalid && (c.touched || c.dirty);
  }

  erro(path: string): string {
    const e = this.form.get(path)?.errors;
    if (!e) return '';
    if (e['server']) return String(e['server']);
    if (e['required']) return 'Campo obrigatório';
    if (e['positivo']) return 'Informe um valor maior que zero';
    if (e['min']) return 'O valor não pode ser negativo';
    if (e['iso6346']) return 'Número inválido (ISO 6346: 4 letras, 7 dígitos e dígito verificador válido)';
    if (e['brutoDiferente']) return 'O peso bruto deve ser igual a tara + líquido';
    if (e['matDatepickerParse']) return 'Data inválida (use dd/MM/aaaa)';
    if (e['antesEtd']) return 'Deve ser igual ou posterior ao ETD';
    if (e['https']) return 'Informe uma URL https válida';
    if (e['maxlength']) return `Máximo de ${e['maxlength'].requiredLength} caracteres`;
    if (e['refInvalid']) return 'Selecione um item da lista';
    return 'Valor inválido';
  }

  // --- Financeiro ------------------------------------------------------------------------

  money(v: number | null | undefined, moeda?: string | null): string { return formatMoney(v, moeda ?? this.moedaAtual); }

  get totalBrl(): string {
    const f = this.financeiroConvertido;
    if (!f) return this.isEditing ? 'Sem dados' : 'Disponível após salvar';
    if (f.totalCostBrl.semDados || f.totalCostBrl.valor == null) return 'Sem dados';
    return formatMoney(f.totalCostBrl.valor, 'BRL');
  }

  get ptaxInfo(): string {
    const f = this.financeiroConvertido;
    if (!f || f.totalCostBrl.semDados) return f?.totalCostBrl.motivo ?? 'Cotação PTAX indisponível';
    return f.ptaxDate ? `PTAX de ${isoToBrText(f.ptaxDate)}` : '';
  }

  // --- Ações -----------------------------------------------------------------------------

  cancelar(): void {
    this.router.navigate(['/home-logged/logistica/embarque']);
  }

  transicionar(destino: ShipmentStatus): void {
    if (!this.embarqueId || this.transicionando) return;
    this.transicionando = true;
    this.erroGeral = '';
    this.svc.transicionar(this.embarqueId, destino).subscribe({
      next: (e) => {
        this.transicionando = false;
        this.embarque = this.embarque ? { ...this.embarque, shipmentStatus: e.shipmentStatus, version: e.version } : e;
        this.snack.open(`Status alterado para ${this.statusLabel[e.shipmentStatus]}.`, 'Fechar', { duration: 3500 });
      },
      error: (e) => { this.transicionando = false; this.erroGeral = embarqueErrorMessage(e); }
    });
  }

  salvar(): void {
    if (this.saving || this.somenteLeitura) return;
    this.erroGeral = '';
    this.form.markAllAsTouched();
    if (this.isEditing && !this.form.get('shipmentNumber')!.value.trim()) {
      this.form.get('shipmentNumber')!.setErrors({ required: true });
    }
    if (this.form.invalid) {
      const primeiro = this.primeiroInvalido(this.form, '');
      if (primeiro) this.selectedTab = abaDoCampo(primeiro);
      this.erroGeral = 'Corrija os campos destacados antes de salvar.';
      return;
    }
    const input = toEmbarqueInput(this.form, this.isEditing, this.embarque?.version);
    const req = this.isEditing ? this.svc.updateEmbarque(this.embarqueId!, input) : this.svc.createEmbarque(input);
    this.saving = true;
    req.subscribe({
      next: (e) => {
        this.saving = false;
        this.form.markAsPristine();
        this.snack.open(this.isEditing ? 'Embarque atualizado com sucesso.' : `Embarque ${e.shipmentNumber} criado com sucesso.`,
          'Fechar', { duration: 3500 });
        this.router.navigate(['/home-logged/logistica/embarque/detalhes', e.id]);
      },
      error: (err) => { this.saving = false; this.tratarErroSalvar(err as ErroApi); }
    });
  }

  private primeiroInvalido(g: AbstractControl, prefixo: string): string | null {
    const filhos = (g as FormGroup | FormArray).controls as Record<string, AbstractControl> | AbstractControl[] | undefined;
    if (!filhos) return null;
    for (const k of Object.keys(filhos)) {
      const c = (filhos as Record<string, AbstractControl>)[k];
      const path = prefixo ? `${prefixo}.${k}` : k;
      if ((c as FormGroup).controls) {
        const r = this.primeiroInvalido(c, path);
        if (r) return r;
      } else if (c.invalid) return path;
    }
    return null;
  }

  private tratarErroSalvar(err: ErroApi): void {
    const corr = err.correlationId ? ` (código de correlação: ${err.correlationId})` : '';
    if (err.status === 409) {
      const txt = `${err.code ?? ''} ${err.message ?? ''}`;
      if (/vers|stale|optimistic|alterad/i.test(txt)) {
        this.erroGeral = `O embarque foi alterado por outra pessoa. Recarregue a página para ver a versão atual e refaça a edição.${corr}`;
      } else {
        this.erroGeral = `Já existe um embarque com este número. Informe outro número ou deixe em branco para gerar automaticamente.${corr}`;
        this.marcarServidor('shipmentNumber', 'Número de embarque já utilizado');
        this.selectedTab = 0;
      }
      return;
    }
    if (err.status === 422 && Array.isArray(err.errors) && err.errors.length) {
      let primeiraAba: number | null = null;
      const sobras: string[] = [];
      for (const it of err.errors) {
        const path = it.field ? fieldPath(it.field) : '';
        if (path && this.marcarServidor(path, it.message ?? 'Valor inválido')) {
          if (primeiraAba === null) primeiraAba = abaDoCampo(path);
        } else {
          sobras.push(it.field ? `${it.field}: ${it.message ?? ''}` : (it.message ?? ''));
        }
      }
      if (primeiraAba !== null) this.selectedTab = primeiraAba;
      this.erroGeral = `Há dados inválidos no formulário.${sobras.length ? ' ' + sobras.join('; ') : ''}${corr}`;
      return;
    }
    this.erroGeral = err.message || 'Não foi possível salvar o embarque.';
  }

  private marcarServidor(path: string, msg: string): boolean {
    const c = this.form.get(path);
    if (!c) return false;
    c.setErrors({ ...(c.errors ?? {}), server: msg });
    c.markAsTouched();
    // O erro some sozinho: a próxima edição do campo reexecuta os validators e substitui os erros.
    return true;
  }
}
