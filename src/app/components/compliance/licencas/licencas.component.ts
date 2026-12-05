import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AbstractControl, FormControl, FormGroup, ReactiveFormsModule, ValidationErrors } from '@angular/forms';
import { Subscription, debounceTime, distinctUntilChanged } from 'rxjs';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatDatepickerModule } from '@angular/material/datepicker';

import {
  LicencaFiltro,
  LicencasHttpService,
  mensagemErroLicenca,
} from '../../../services/compliance/licencas-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { parseIsoDate, toIsoDate } from '../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import { saveBlob } from '../../../shared/utils/file-download';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { LicencaDialogComponent } from './licenca-dialog/licenca-dialog.component';
import { LicencaDetailDialogComponent } from './licenca-detail-dialog/licenca-detail-dialog.component';
import {
  RenovarLicencaDialogComponent,
  ValidarExportacaoDialogComponent,
} from './licencas-acoes-dialogs.component';
import {
  LicencaKpis,
  LicencaResumo,
  LicencaStatus,
  LicencaTipo,
  Restricao,
  RestricaoSeveridade,
  RestricaoTipo,
  Risco,
} from '../../../../types/licencas';

export const LICENCA_TIPO_LABELS: Record<LicencaTipo, string> = {
  EXPORTACAO: 'Exportação',
  REGISTRO_ESPECIAL: 'Reg. Especial',
  SANITARIA: 'Sanitária',
  FITOSSANITARIA: 'Fitossanitária',
  AMBIENTAL: 'Ambiental',
  PRODUTOS_CONTROLADOS: 'Prod. Controlados',
  OUTRAS: 'Outras',
};

export const LICENCA_STATUS_LABELS: Record<LicencaStatus, string> = {
  ATIVA: 'Ativa',
  PENDENTE: 'Pendente',
  EM_RENOVACAO: 'Em Renovação',
  SUSPENSA: 'Suspensa',
  VENCIDA: 'Vencida',
  CANCELADA: 'Cancelada',
};

export const RISCO_LABELS: Record<Risco, string> = {
  MUITO_BAIXO: 'Muito Baixo',
  BAIXO: 'Baixo',
  MEDIO: 'Médio',
  ALTO: 'Alto',
  CRITICO: 'Crítico',
};

const RESTRICAO_TIPO_LABELS: Record<RestricaoTipo, string> = {
  EMBARGO: 'Embargo',
  PROIBICAO: 'Proibição',
  RESTRICAO_SANITARIA: 'Restrição sanitária',
  RESTRICAO_FITOSSANITARIA: 'Restrição fitossanitária',
  SANCAO: 'Sanção',
  OUTRA: 'Outra',
};

const SEVERIDADE_PARA_RISCO: Record<RestricaoSeveridade, Risco> = {
  BAIXA: 'BAIXO',
  MEDIA: 'MEDIO',
  ALTA: 'ALTO',
  CRITICA: 'CRITICO',
};

const SEVERIDADE_LABELS: Record<RestricaoSeveridade, string> = {
  BAIXA: 'Baixa',
  MEDIA: 'Média',
  ALTA: 'Alta',
  CRITICA: 'Crítica',
};

const MSG_INTERVALO = 'Data início deve ser menor ou igual à data fim';

/** Início > fim (os dois preenchidos e válidos). */
function intervaloValidade(group: AbstractControl): ValidationErrors | null {
  const ini = group.get('validadeInicio')?.value as Date | null;
  const fim = group.get('validadeFim')?.value as Date | null;
  return ini && fim && ini.getTime() > fim.getTime() ? { intervalo: true } : null;
}

@Component({
  selector: 'app-licencas',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatCardModule,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    MatPaginatorModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatSnackBarModule,
    MatProgressBarModule,
    MatTooltipModule,
    MatDatepickerModule,
    MatDialogModule,
    RefAutocompleteComponent,
    HasPermissionDirective,
  ],
  providers: PT_BR_DATE_PROVIDERS,
  templateUrl: './licencas.component.html',
  styleUrls: ['./licencas.component.scss'],
})
export class LicencasComponent implements OnInit {
  private readonly svc = inject(LicencasHttpService);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  private readonly destroyRef = inject(DestroyRef);

  // Dados
  readonly itens = signal<LicencaResumo[]>([]);
  readonly total = signal(0);
  readonly kpis = signal<LicencaKpis | null>(null);
  readonly kpisErro = signal<string | null>(null);
  readonly restricoes = signal<Restricao[]>([]);
  readonly restricoesErro = signal<string | null>(null);
  readonly erro = signal<string | null>(null);

  // Estado de UI
  readonly carregando = signal(false);
  readonly acaoEmAndamento = signal(false);
  readonly orgaos = signal<RefOption[]>([]);
  readonly paises = signal<RefOption[]>([]);
  readonly opcoesCarregando = signal(true);

  page = 0;
  size = 20;
  readonly pageSizes = [10, 20, 50, 100];
  readonly msgIntervalo = MSG_INTERVALO;

  readonly displayedColumns: string[] = [
    'licenseNumber', 'licenseType', 'company', 'productName', 'destinationCountry', 'regulatoryBody',
    'status', 'expiryDate', 'complianceScore', 'risk', 'actions',
  ];

  readonly tipos = Object.keys(LICENCA_TIPO_LABELS) as LicencaTipo[];
  readonly statuses = Object.keys(LICENCA_STATUS_LABELS) as LicencaStatus[];
  readonly riscos = Object.keys(RISCO_LABELS) as Risco[];

  readonly filterForm = new FormGroup(
    {
      q: new FormControl<string>('', { nonNullable: true }),
      tipo: new FormControl<LicencaTipo | ''>('', { nonNullable: true }),
      status: new FormControl<LicencaStatus | ''>('', { nonNullable: true }),
      orgaoId: new FormControl<string>('', { nonNullable: true }),
      pais: new FormControl<string>('', { nonNullable: true }),
      risco: new FormControl<Risco | ''>('', { nonNullable: true }),
      validadeInicio: new FormControl<Date | null>(null),
      validadeFim: new FormControl<Date | null>(null),
    },
    { validators: intervaloValidade },
  );

  private listaSub?: Subscription;
  private kpisSub?: Subscription;

  ngOnInit(): void {
    this.carregarOpcoes();
    this.recarregar();
    this.carregarRestricoes();

    this.filterForm.valueChanges
      .pipe(
        debounceTime(300),
        distinctUntilChanged((a, b) => JSON.stringify(a) === JSON.stringify(b)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(() => {
        if (this.filterForm.invalid) return; // data digitada incompleta ou início > fim: não consulta
        this.page = 0;
        this.recarregar();
      });
  }

  // --- Permissões e dados ---

  private carregarOpcoes(): void {
    let pendentes = 2;
    const fim = () => { if (--pendentes === 0) this.opcoesCarregando.set(false); };
    this.svc.orgaosReguladores().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.orgaos.set(l); fim(); },
      error: () => { this.orgaos.set([]); fim(); },
    });
    this.svc.paises().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.paises.set(l); fim(); },
      error: () => { this.paises.set([]); fim(); },
    });
  }

  private filtro(): LicencaFiltro {
    const v = this.filterForm.getRawValue();
    return {
      q: v.q,
      tipo: v.tipo,
      status: v.status,
      orgaoId: v.orgaoId,
      pais: v.pais,
      risco: v.risco,
      validadeInicio: toIsoDate(v.validadeInicio),
      validadeFim: toIsoDate(v.validadeFim),
    };
  }

  recarregar(): void {
    this.carregarKpis();
    this.carregarLista();
  }

  carregarKpis(): void {
    this.kpisSub?.unsubscribe();
    this.kpisSub = this.svc.kpis(this.filtro()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (k) => { this.kpis.set(k); this.kpisErro.set(null); },
      error: (e) => { this.kpis.set(null); this.kpisErro.set(mensagemErroLicenca(e)); },
    });
  }

  carregarLista(): void {
    this.listaSub?.unsubscribe();
    this.carregando.set(true);
    this.erro.set(null);
    this.listaSub = this.svc.listar(this.filtro(), this.page, this.size)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (r) => {
          this.itens.set(r.content ?? []);
          this.total.set(r.totalElements ?? 0);
          this.carregando.set(false);
        },
        error: (e) => {
          this.itens.set([]);
          this.total.set(0);
          this.erro.set(mensagemErroLicenca(e));
          this.carregando.set(false);
        },
      });
  }

  carregarRestricoes(): void {
    this.svc.restricoes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.restricoes.set(l ?? []); this.restricoesErro.set(null); },
      error: (e) => { this.restricoes.set([]); this.restricoesErro.set(mensagemErroLicenca(e)); },
    });
  }

  onPage(e: PageEvent): void {
    this.page = e.pageIndex;
    this.size = e.pageSize;
    this.carregarLista();
  }

  /** Limpar: zera todos os filtros e recarrega sem filtros. */
  clearFilters(): void {
    this.page = 0;
    this.filterForm.reset(
      { q: '', tipo: '', status: '', orgaoId: '', pais: '', risco: '', validadeInicio: null, validadeFim: null },
      { emitEvent: false },
    );
    this.recarregar();
  }

  // --- Ações ---

  selectLicense(l: LicencaResumo): void {
    this.dialog
      .open(LicencaDetailDialogComponent, {
        width: '1000px',
        maxWidth: '95vw',
        maxHeight: '92vh',
        panelClass: 'licenca-detail-panel',
        data: { licencaId: l.id },
      })
      .afterClosed()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((alterado: unknown) => {
        if (alterado) this.recarregarTudo();
      });
  }

  createLicense(): void {
    this.dialog
      .open(LicencaDialogComponent, {
        width: '90vw',
        maxWidth: '900px',
        height: '85vh',
        maxHeight: '750px',
        panelClass: 'licenca-dialog-container',
        data: {},
      })
      .afterClosed()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((criada: unknown) => {
        if (criada) {
          this.snackBar.open('Licença criada com sucesso!', 'OK', { duration: 3000 });
          this.recarregarTudo();
        }
      });
  }

  renewLicense(l: LicencaResumo): void {
    this.dialog
      .open(RenovarLicencaDialogComponent, { width: '420px', maxWidth: '95vw', data: { licenca: l } })
      .afterClosed()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((renovada) => {
        if (renovada) {
          this.snackBar.open(`Licença ${l.licenseNumber} renovada com sucesso.`, 'OK', { duration: 4000 });
          this.recarregarTudo();
        }
      });
  }

  validateLicense(l: LicencaResumo): void {
    if (this.acaoEmAndamento()) return;
    this.acaoEmAndamento.set(true);
    this.svc.validar(l.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (vs) => {
        const naoConformes = vs.filter((v) => v.status === 'NAO_CONFORME').length;
        const msg = naoConformes === 0
          ? `Licença ${l.licenseNumber} validada: nenhuma não conformidade.`
          : `Licença ${l.licenseNumber} validada: ${naoConformes} não conformidade(s).`;
        this.snackBar.open(msg, 'OK', { duration: 5000 });
        this.acaoEmAndamento.set(false);
        this.recarregarTudo();
      },
      error: (e) => this.falhaAcao(e),
    });
  }

  validateExport(): void {
    this.dialog
      .open(ValidarExportacaoDialogComponent, { width: '480px', maxWidth: '95vw' })
      .afterClosed()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((r) => {
        if (!r) return;
        const n = r.issues?.length ?? 0;
        const score = r.score === undefined || r.score === null ? 'Sem dados' : String(r.score);
        const msg = r.canProceed
          ? `Exportação liberada (score de compliance: ${score}) com ${n} pendência(s).`
          : `Exportação BLOQUEADA (score de compliance: ${score}) com ${n} pendência(s).`;
        this.snackBar.open(msg, 'OK', { duration: 7000 });
        this.carregarKpis();
      });
  }

  syncData(): void {
    if (this.acaoEmAndamento()) return;
    this.acaoEmAndamento.set(true);
    this.svc.sincronizar().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => {
        const msg = r.notConfigured
          ? 'Integração com os órgãos não configurada. Nenhuma licença foi consultada.'
          : `Sincronização concluída: ${r.consulted} consultada(s), ${r.updated} atualizada(s), `
            + `${r.withoutIntegration} sem integração, ${r.failed} com falha.`;
        this.snackBar.open(msg, 'OK', { duration: 7000 });
        this.acaoEmAndamento.set(false);
        this.recarregarTudo();
      },
      error: (e) => this.falhaAcao(e),
    });
  }

  exportPDF(): void {
    if (this.acaoEmAndamento()) return;
    this.acaoEmAndamento.set(true);
    this.svc.relatorioPdf(this.filtro()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (blob) => {
        saveBlob(blob, 'licencas.pdf');
        this.acaoEmAndamento.set(false);
        this.snackBar.open('Relatório de licenças gerado.', 'OK', { duration: 3000 });
      },
      error: (e) => this.falhaAcao(e),
    });
  }

  private recarregarTudo(): void {
    this.recarregar();
    this.carregarRestricoes();
  }

  private falhaAcao(e: unknown): void {
    this.acaoEmAndamento.set(false);
    this.snackBar.open(mensagemErroLicenca(e), 'Fechar', { duration: 7000 });
  }

  // --- Apresentação ---

  get intervaloInvalido(): boolean {
    return this.filterForm.hasError('intervalo');
  }

  get temFiltros(): boolean {
    const v = this.filterForm.getRawValue();
    return !!(v.q.trim() || v.tipo || v.status || v.orgaoId || v.pais || v.risco || v.validadeInicio || v.validadeFim);
  }

  formatDate(iso: string | undefined): string {
    const d = parseIsoDate(iso);
    return d ? d.toLocaleDateString('pt-BR') : 'Sem dados';
  }

  getLicenseTypeLabel(t: LicencaTipo): string { return LICENCA_TIPO_LABELS[t] ?? t; }
  getStatusLabel(s: LicencaStatus): string { return LICENCA_STATUS_LABELS[s] ?? s; }
  getRiskLabel(r: Risco | undefined): string { return r ? (RISCO_LABELS[r] ?? r) : 'Sem dados'; }
  getRestricaoTipoLabel(t: RestricaoTipo): string { return RESTRICAO_TIPO_LABELS[t] ?? t; }
  getSeveridadeLabel(s: RestricaoSeveridade): string { return SEVERIDADE_LABELS[s] ?? s; }

  getLicenseTypeClass(t: LicencaTipo): string {
    const map: Record<LicencaTipo, string> = {
      EXPORTACAO: 'type-exportacao',
      REGISTRO_ESPECIAL: 'type-registro',
      SANITARIA: 'type-sanitaria',
      FITOSSANITARIA: 'type-fitossanitaria',
      AMBIENTAL: 'type-ambiental',
      PRODUTOS_CONTROLADOS: 'type-controlados',
      OUTRAS: 'type-outras',
    };
    return map[t] ?? '';
  }

  getStatusColor(s: LicencaStatus): string {
    const map: Record<LicencaStatus, string> = {
      ATIVA: 'status-valida',
      VENCIDA: 'status-vencida',
      PENDENTE: 'status-pendente',
      EM_RENOVACAO: 'status-renovacao',
      SUSPENSA: 'status-suspensa',
      CANCELADA: 'status-cancelada',
    };
    return map[s] ?? '';
  }

  getRiskClass(r: Risco | undefined): string {
    const map: Record<Risco, string> = {
      MUITO_BAIXO: 'risk-muito-baixo',
      BAIXO: 'risk-baixo',
      MEDIO: 'risk-medio',
      ALTO: 'risk-alto',
      CRITICO: 'risk-critico',
    };
    return r ? (map[r] ?? '') : '';
  }

  getSeveridadeClass(s: RestricaoSeveridade): string {
    return this.getRiskClass(SEVERIDADE_PARA_RISCO[s]);
  }

  getScoreColor(score: number): string {
    if (score >= 85) return 'score-excellent';
    if (score >= 70) return 'score-good';
    if (score >= 50) return 'score-average';
    return 'score-poor';
  }

  getRowClass(l: LicencaResumo): string {
    const classes: string[] = [];
    if (l.effectiveStatus === 'VENCIDA') classes.push('row-vencida');
    if (l.risk === 'ALTO' || l.risk === 'CRITICO') classes.push('row-risco-alto');
    return classes.join(' ');
  }

  isExpired(l: LicencaResumo): boolean {
    return l.effectiveStatus === 'VENCIDA';
  }

  isExpiringSoon(l: LicencaResumo): boolean {
    return l.effectiveStatus === 'ATIVA' && l.daysToExpiry !== undefined && l.daysToExpiry >= 0 && l.daysToExpiry <= 30;
  }

  podeRenovar(l: LicencaResumo): boolean {
    return l.effectiveStatus !== 'CANCELADA';
  }

  valorKpi(v: number | undefined | null): string {
    return v === undefined || v === null ? 'Sem dados' : String(v);
  }
}
