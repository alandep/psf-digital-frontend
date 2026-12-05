import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatTabChangeEvent, MatTabsModule } from '@angular/material/tabs';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { Observable } from 'rxjs';

import {
  CampoSugestao,
  LicencaDocumento,
  LicencaIa,
  LicencasHttpService,
  OcrResultado,
  PlanoAcaoEntrada,
  PlanoEvidencia,
  mensagemErroLicenca,
} from '../../../../services/compliance/licencas-http.service';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { parseIsoDate, toIsoDate } from '../../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import { HasPermissionDirective } from '../../../../directives/has-permission.directive';
import {
  ExigenciaPais,
  LicencaDetalhe,
  LicencaStatus,
  PlanoAcao,
  PlanoAcaoPrioridade,
  PlanoAcaoStatus,
  Restricao,
  TimelineEvento,
  ValidacaoExportacao,
  Verificacao,
} from '../../../../../types/licencas';
import { LicencaDialogComponent } from '../licenca-dialog/licenca-dialog.component';
import { RenovarLicencaDialogComponent, ValidarExportacaoDialogComponent } from '../licencas-acoes-dialogs.component';
import { LicencaMotivoDialogComponent } from './licenca-motivo-dialog.component';
import {
  CAMPO_SUGESTAO_LABEL,
  LABELS_FALLBACK,
  OCR_STATUS_LABEL,
  PLANO_STATUS_LABEL,
  PRIORIDADE_LABEL,
  RESTRICAO_TIPO_LABEL,
  RISCO_LABEL,
  SEVERIDADE_LABEL,
  STATUS_LABEL,
  TIPO_LABEL,
  VERIFICACAO_STATUS_LABEL,
  VERIFICACAO_TIPO_LABEL,
  erroArquivoAnexo,
} from './licenca-detail-labels';

export interface LicencaDetailDialogData { licencaId: string; }

const ABA_DADOS = 0;
const ABA_VALIDACOES = 1;
const ABA_EXIGENCIAS = 2;
const ABA_RESTRICOES = 3;
const ABA_PLANOS = 4;
const ABA_TIMELINE = 5;
const ABA_DOCUMENTOS = 6;

const TAMANHO_PAGINA_TIMELINE = 50;
const CAMPOS_SUGESTAO_VALIDOS: readonly string[] = [
  'officialNumber', 'regulatoryBodyId', 'productId', 'destinationCountryCode', 'issueDate', 'expiryDate',
];

/** Rota de cada tipo de registro de origem (`sourceKind`/`kind` do contrato). */
const ROTA_ORIGEM: Record<string, (id: string) => string | null> = {
  EXPORTACAO: (id) => `/exportacao/detalhes/${encodeURIComponent(id)}`,
  EXIGENCIA: () => '/documentos/certificados',
  CERTIFICADO: () => '/documentos/certificados',
  DUE: () => '/documentos/due',
};

/**
 * Detalhe da licença em sete abas. Fecha com `true` quando algo mudou (a lista recarrega).
 * Sem dado real a tela mostra "Sem dados" com o motivo; nada é estimado no frontend.
 */
@Component({
  selector: 'app-licenca-detail-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatTabsModule,
    MatIconModule,
    MatButtonModule,
    MatProgressBarModule,
    MatTooltipModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatDatepickerModule,
    MatCheckboxModule,
    MatSnackBarModule,
    RefAutocompleteComponent,
    HasPermissionDirective,
  ],
  providers: PT_BR_DATE_PROVIDERS,
  templateUrl: './licenca-detail-dialog.component.html',
  styleUrls: ['./licenca-detail-dialog.component.scss'],
})
export class LicencaDetailDialogComponent implements OnInit {
  private readonly data = inject<LicencaDetailDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject<MatDialogRef<LicencaDetailDialogComponent, boolean>>(MatDialogRef);
  private readonly svc = inject(LicencasHttpService);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly snackBar = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  // Cabeçalho / Dados Gerais
  readonly licenca = signal<LicencaDetalhe | null>(null);
  readonly carregando = signal(true);
  readonly erro = signal<string | null>(null);
  readonly acaoEmAndamento = signal(false);
  readonly abaAtual = signal(ABA_DADOS);
  readonly sincMensagem = signal<string | null>(null);

  // Abas (carregadas ao abrir)
  readonly validacoes = signal<Verificacao[]>([]);
  readonly exigencias = signal<ExigenciaPais[]>([]);
  readonly restricoes = signal<Restricao[]>([]);
  readonly planos = signal<PlanoAcao[]>([]);
  readonly timeline = signal<TimelineEvento[]>([]);
  readonly timelineTemMais = signal(false);
  readonly documentos = signal<LicencaDocumento[]>([]);
  readonly ia = signal<LicencaIa | null>(null);
  readonly iaErro = signal<string | null>(null);
  readonly carregandoAba = signal<Record<number, boolean>>({});
  readonly erroAba = signal<Record<number, string | null>>({});
  private readonly abasCarregadas = new Set<number>();
  private timelinePagina = 0;

  // Planos de ação
  readonly responsaveis = signal<RefOption[]>([]);
  readonly planoEmEdicao = signal<PlanoAcao | 'novo' | null>(null);
  readonly planoErro = signal<string | null>(null);
  readonly planoSalvando = signal(false);
  readonly evidencias = signal<Record<string, PlanoEvidencia[]>>({});
  readonly planoExpandido = signal<string | null>(null);
  readonly prioridades = Object.keys(PRIORIDADE_LABEL) as PlanoAcaoPrioridade[];
  readonly planoStatuses = Object.keys(PLANO_STATUS_LABEL) as PlanoAcaoStatus[];
  readonly planoForm = new FormGroup({
    title: new FormControl<string>('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(150)] }),
    description: new FormControl<string>('', { nonNullable: true, validators: [Validators.maxLength(1000)] }),
    responsibleId: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    dueDate: new FormControl<Date | null>(null, [Validators.required]),
    priority: new FormControl<PlanoAcaoPrioridade>('MEDIA', { nonNullable: true, validators: [Validators.required] }),
    status: new FormControl<PlanoAcaoStatus>('ABERTO', { nonNullable: true, validators: [Validators.required] }),
  });

  // Documentos e OCR
  readonly enviandoArquivo = signal(false);
  readonly arquivoErro = signal<string | null>(null);
  readonly ocrEmAndamento = signal<string | null>(null);
  readonly ocr = signal<OcrResultado | null>(null);
  readonly sugestoesMarcadas = signal<ReadonlySet<string>>(new Set());

  // Validar Exportação
  readonly validacaoExportacao = signal<ValidacaoExportacao | null>(null);

  private alterado = false;

  ngOnInit(): void {
    this.carregarDetalhe();
  }

  // --- Carga ---

  private carregarDetalhe(): void {
    this.carregando.set(true);
    this.erro.set(null);
    this.svc.obter(this.data.licencaId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.licenca.set(l); this.carregando.set(false); },
      error: (e) => { this.erro.set(mensagemErroLicenca(e)); this.carregando.set(false); },
    });
  }

  onAbaMudou(e: MatTabChangeEvent): void {
    this.abaAtual.set(e.index);
    this.carregarAba(e.index);
  }

  private carregarAba(aba: number, forcar = false): void {
    if (aba === ABA_DADOS) return;
    if (!forcar && this.abasCarregadas.has(aba)) return;
    this.abasCarregadas.add(aba);
    const id = this.data.licencaId;
    switch (aba) {
      case ABA_VALIDACOES:
        this.pedir(aba, this.svc.validacoes(id), (v) => this.validacoes.set(v));
        break;
      case ABA_EXIGENCIAS:
        this.pedir(aba, this.svc.exigencias(id), (v) => this.exigencias.set(v));
        break;
      case ABA_RESTRICOES:
        this.pedir(aba, this.svc.restricoesDaLicenca(id), (v) => this.restricoes.set(v));
        break;
      case ABA_PLANOS:
        this.pedir(aba, this.svc.planosAcao(id), (v) => this.planos.set(v));
        if (this.responsaveis().length === 0) {
          this.svc.responsaveis().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
            next: (l) => this.responsaveis.set(l),
            error: (e) => this.planoErro.set(mensagemErroLicenca(e)),
          });
        }
        break;
      case ABA_TIMELINE:
        this.timelinePagina = 0;
        this.pedir(aba, this.svc.timeline(id, 0), (v) => {
          this.timeline.set(v);
          this.timelineTemMais.set(v.length >= TAMANHO_PAGINA_TIMELINE);
        });
        break;
      case ABA_DOCUMENTOS:
        this.pedir(aba, this.svc.documentos(id), (v) => this.documentos.set(v));
        this.iaErro.set(null);
        this.svc.ia(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
          next: (r) => this.ia.set(r),
          error: (e) => { this.ia.set(null); this.iaErro.set(mensagemErroLicenca(e)); },
        });
        break;
    }
  }

  private pedir<T>(aba: number, obs: Observable<T>, aplicar: (v: T) => void): void {
    this.carregandoAba.update((m) => ({ ...m, [aba]: true }));
    this.erroAba.update((m) => ({ ...m, [aba]: null }));
    obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (v) => { aplicar(v); this.carregandoAba.update((m) => ({ ...m, [aba]: false })); },
      error: (e) => {
        this.abasCarregadas.delete(aba); // permite tentar de novo
        this.carregandoAba.update((m) => ({ ...m, [aba]: false }));
        this.erroAba.update((m) => ({ ...m, [aba]: mensagemErroLicenca(e) }));
      },
    });
  }

  tentarNovamente(aba: number): void {
    this.carregarAba(aba, true);
  }

  carregarMaisTimeline(): void {
    const proxima = this.timelinePagina + 1;
    this.carregandoAba.update((m) => ({ ...m, [ABA_TIMELINE]: true }));
    this.svc.timeline(this.data.licencaId, proxima).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (v) => {
        this.timelinePagina = proxima;
        this.timeline.update((l) => [...l, ...v]);
        this.timelineTemMais.set(v.length >= TAMANHO_PAGINA_TIMELINE);
        this.carregandoAba.update((m) => ({ ...m, [ABA_TIMELINE]: false }));
      },
      error: (e) => {
        this.carregandoAba.update((m) => ({ ...m, [ABA_TIMELINE]: false }));
        this.erroAba.update((m) => ({ ...m, [ABA_TIMELINE]: mensagemErroLicenca(e) }));
      },
    });
  }

  /** Após uma alteração: recarrega o cabeçalho e as abas já abertas. */
  private aposAlteracao(): void {
    this.alterado = true;
    this.carregarDetalhe();
    const aberta = this.abaAtual();
    this.abasCarregadas.clear();
    this.ocr.set(null);
    this.carregarAba(aberta, true);
  }

  // --- Ações do cabeçalho ---

  podeAgir(): boolean {
    const l = this.licenca();
    return !!l && l.effectiveStatus !== 'CANCELADA' && !this.acaoEmAndamento();
  }

  editar(): void {
    const l = this.licenca();
    if (!l) return;
    this.dialog
      .open(LicencaDialogComponent, {
        width: '90vw', maxWidth: '900px', height: '85vh', maxHeight: '750px',
        panelClass: 'licenca-dialog-container', data: { licenca: l },
      })
      .afterClosed().pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((r) => { if (r) { this.snackBar.open('Licença atualizada.', 'OK', { duration: 3000 }); this.aposAlteracao(); } });
  }

  validar(): void {
    if (this.acaoEmAndamento()) return;
    this.acaoEmAndamento.set(true);
    this.svc.validar(this.data.licencaId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (vs) => {
        const n = vs.filter((v) => v.status === 'NAO_CONFORME').length;
        this.snackBar.open(n === 0 ? 'Validação concluída: nenhuma não conformidade.' : `Validação concluída: ${n} não conformidade(s).`,
          'OK', { duration: 5000 });
        this.acaoEmAndamento.set(false);
        this.aposAlteracao();
      },
      error: (e) => this.falhaAcao(e),
    });
  }

  renovar(): void {
    const l = this.licenca();
    if (!l) return;
    this.dialog.open(RenovarLicencaDialogComponent, { width: '420px', maxWidth: '95vw', data: { licenca: l } })
      .afterClosed().pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((r) => { if (r) { this.snackBar.open('Licença renovada.', 'OK', { duration: 4000 }); this.aposAlteracao(); } });
  }

  suspenderOuCancelar(acao: 'suspender' | 'cancelar'): void {
    const l = this.licenca();
    if (!l) return;
    this.dialog.open(LicencaMotivoDialogComponent, { width: '460px', maxWidth: '95vw', data: { acao, licenca: l } })
      .afterClosed().pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((r) => {
        if (r) {
          this.snackBar.open(acao === 'suspender' ? 'Licença suspensa.' : 'Licença cancelada.', 'OK', { duration: 4000 });
          this.aposAlteracao();
        }
      });
  }

  sincronizar(): void {
    if (this.acaoEmAndamento()) return;
    this.acaoEmAndamento.set(true);
    this.sincMensagem.set(null);
    this.svc.sincronizar().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => {
        this.sincMensagem.set(r.notConfigured
          ? 'Não configurado: a integração com os órgãos não está configurada. O último status oficial registrado foi mantido.'
          : `Sincronização concluída: ${r.consulted} consultada(s), ${r.updated} atualizada(s), `
            + `${r.withoutIntegration} sem integração, ${r.failed} com falha.`);
        this.acaoEmAndamento.set(false);
        this.aposAlteracao();
      },
      error: (e) => this.falhaAcao(e),
    });
  }

  validarExportacao(): void {
    this.dialog.open(ValidarExportacaoDialogComponent, { width: '480px', maxWidth: '95vw' })
      .afterClosed().pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((r) => { if (r) this.validacaoExportacao.set(r); });
  }

  /** Abre o registro de origem de uma verificação ou pendência. */
  abrirOrigem(kind: string, id: string): void {
    const k = (kind ?? '').toUpperCase();
    if (k === 'LICENCA' && id === this.data.licencaId) { this.abaAtual.set(ABA_DADOS); return; }
    if (k === 'RESTRICAO') { this.abaAtual.set(ABA_RESTRICOES); this.carregarAba(ABA_RESTRICOES); return; }
    const rota = ROTA_ORIGEM[k]?.(id);
    if (!rota) {
      this.snackBar.open('Não há tela para abrir este tipo de registro.', 'OK', { duration: 4000 });
      return;
    }
    this.fechar();
    void this.router.navigateByUrl(rota);
  }

  private falhaAcao(e: unknown): void {
    this.acaoEmAndamento.set(false);
    this.snackBar.open(mensagemErroLicenca(e), 'Fechar', { duration: 7000 });
  }

  // --- Planos de ação ---

  novoPlano(): void {
    this.planoForm.reset({ title: '', description: '', responsibleId: '', dueDate: null, priority: 'MEDIA', status: 'ABERTO' });
    this.planoErro.set(null);
    this.planoEmEdicao.set('novo');
  }

  editarPlano(p: PlanoAcao): void {
    this.planoForm.reset({
      title: p.title,
      description: p.description ?? '',
      responsibleId: p.responsibleId,
      dueDate: parseIsoDate(p.dueDate),
      priority: p.priority,
      status: p.status,
    });
    this.planoErro.set(null);
    this.planoEmEdicao.set(p);
  }

  cancelarEdicaoPlano(): void {
    this.planoEmEdicao.set(null);
  }

  salvarPlano(): void {
    const alvo = this.planoEmEdicao();
    if (!alvo || this.planoSalvando()) return;
    this.planoForm.markAllAsTouched();
    if (this.planoForm.invalid) return;
    const v = this.planoForm.getRawValue();
    const req: PlanoAcaoEntrada = {
      title: v.title.trim(),
      description: v.description.trim() || undefined,
      responsibleId: v.responsibleId,
      dueDate: toIsoDate(v.dueDate) as string,
      priority: v.priority,
      status: v.status,
    };
    this.enviarPlano(alvo, req);
  }

  concluirPlano(p: PlanoAcao): void {
    this.enviarPlano(p, {
      title: p.title,
      description: p.description,
      responsibleId: p.responsibleId,
      dueDate: p.dueDate,
      priority: p.priority,
      status: 'CONCLUIDO',
    });
  }

  private enviarPlano(alvo: PlanoAcao | 'novo', req: PlanoAcaoEntrada): void {
    const id = this.data.licencaId;
    this.planoSalvando.set(true);
    this.planoErro.set(null);
    const chamada = alvo === 'novo'
      ? this.svc.criarPlanoAcao(id, req)
      : this.svc.atualizarPlanoAcao(id, alvo.id, { ...req, version: alvo.version });
    chamada.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.planoSalvando.set(false);
        this.planoEmEdicao.set(null);
        this.alterado = true;
        this.abasCarregadas.delete(ABA_PLANOS);
        this.carregarAba(ABA_PLANOS, true);
        this.abasCarregadas.delete(ABA_TIMELINE);
      },
      error: (e: Error) => { this.planoSalvando.set(false); this.planoErro.set(e.message || mensagemErroLicenca(e)); },
    });
  }

  alternarEvidencias(p: PlanoAcao): void {
    if (this.planoExpandido() === p.id) { this.planoExpandido.set(null); return; }
    this.planoExpandido.set(p.id);
    this.svc.evidencias(this.data.licencaId, p.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => this.evidencias.update((m) => ({ ...m, [p.id]: l })),
      error: (e) => this.planoErro.set(mensagemErroLicenca(e)),
    });
  }

  anexarEvidencia(p: PlanoAcao, ev: Event): void {
    const input = ev.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    const msg = erroArquivoAnexo(file);
    if (msg) { this.planoErro.set(msg); return; }
    this.planoErro.set(null);
    this.svc.anexarEvidencia(this.data.licencaId, p.id, file).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (e) => {
        this.alterado = true;
        this.evidencias.update((m) => ({ ...m, [p.id]: [...(m[p.id] ?? []), e] }));
      },
      error: (e) => this.planoErro.set(mensagemErroLicenca(e)),
    });
  }

  // --- Documentos, OCR e IA ---

  anexarDocumento(ev: Event): void {
    const input = ev.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    const msg = erroArquivoAnexo(file);
    if (msg) { this.arquivoErro.set(msg); return; }
    this.arquivoErro.set(null);
    this.enviandoArquivo.set(true);
    this.svc.anexarDocumento(this.data.licencaId, file).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => {
        this.enviandoArquivo.set(false);
        this.documentos.update((l) => [d, ...l]);
        this.alterado = true;
        this.abasCarregadas.delete(ABA_TIMELINE);
      },
      error: (e) => { this.enviandoArquivo.set(false); this.arquivoErro.set(mensagemErroLicenca(e)); },
    });
  }

  baixarDocumento(d: LicencaDocumento): void {
    this.svc.downloadDocumento(this.data.licencaId, d.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => window.open(r.url, '_blank', 'noopener'),
      error: (e) => this.arquivoErro.set(mensagemErroLicenca(e)),
    });
  }

  executarOcr(d: LicencaDocumento): void {
    if (this.ocrEmAndamento()) return;
    this.ocrEmAndamento.set(d.id);
    this.arquivoErro.set(null);
    this.svc.executarOcr(this.data.licencaId, d.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => {
        this.ocrEmAndamento.set(null);
        this.ocr.set(r);
        this.sugestoesMarcadas.set(new Set());
        this.documentos.update((l) => l.map((x) => (x.id === d.id ? { ...x, ocrStatus: r.ocrStatus } : x)));
      },
      error: (e) => { this.ocrEmAndamento.set(null); this.arquivoErro.set(mensagemErroLicenca(e)); },
    });
  }

  alternarSugestao(campo: string, marcado: boolean): void {
    this.sugestoesMarcadas.update((s) => {
      const n = new Set(s);
      if (marcado) n.add(campo); else n.delete(campo);
      return n;
    });
  }

  /** Aplica somente os campos que o usuário marcou, por ação explícita. */
  aplicarSugestoes(): void {
    const r = this.ocr();
    const campos = [...this.sugestoesMarcadas()].filter((c) => CAMPOS_SUGESTAO_VALIDOS.includes(c)) as CampoSugestao[];
    if (!r || campos.length === 0 || this.acaoEmAndamento()) return;
    this.acaoEmAndamento.set(true);
    this.svc.aplicarSugestao(this.data.licencaId, r.documentId, campos).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.acaoEmAndamento.set(false);
        this.snackBar.open('Sugestões aplicadas.', 'OK', { duration: 4000 });
        this.aposAlteracao();
      },
      error: (e) => this.falhaAcao(e),
    });
  }

  // --- Apresentação ---

  fechar(): void {
    this.dialogRef.close(this.alterado);
  }

  tipoLabel(t: string | undefined): string { return LABELS_FALLBACK(TIPO_LABEL, t); }
  statusLabel(s: LicencaStatus | undefined): string { return LABELS_FALLBACK(STATUS_LABEL, s); }
  riscoLabel(r: string | undefined): string { return LABELS_FALLBACK(RISCO_LABEL, r); }
  verificacaoTipo(t: string): string { return LABELS_FALLBACK(VERIFICACAO_TIPO_LABEL, t); }
  verificacaoStatus(s: string): string { return LABELS_FALLBACK(VERIFICACAO_STATUS_LABEL, s); }
  restricaoTipo(t: string): string { return LABELS_FALLBACK(RESTRICAO_TIPO_LABEL, t); }
  severidade(s: string): string { return LABELS_FALLBACK(SEVERIDADE_LABEL, s); }
  prioridade(p: string): string { return LABELS_FALLBACK(PRIORIDADE_LABEL, p); }
  planoStatus(s: string): string { return LABELS_FALLBACK(PLANO_STATUS_LABEL, s); }
  ocrStatus(s: string): string { return LABELS_FALLBACK(OCR_STATUS_LABEL, s); }
  campoSugestao(c: string): string { return LABELS_FALLBACK(CAMPO_SUGESTAO_LABEL, c); }

  dataBr(iso: string | undefined): string {
    const d = parseIsoDate(iso);
    return d ? d.toLocaleDateString('pt-BR') : 'Sem dados';
  }

  dataHora(iso: string | undefined): string {
    if (!iso) return 'Sem dados';
    const d = new Date(iso);
    return isNaN(d.getTime()) ? 'Sem dados' : d.toLocaleString('pt-BR');
  }

  /** "Siscomex" ou "MAPA" para o rótulo "Fonte: ...". */
  fonte(source: string | undefined): string {
    const s = (source ?? '').trim();
    if (!s) return 'Sem dados';
    return s.toUpperCase() === 'SISCOMEX' ? 'Siscomex' : s.toUpperCase() === 'MAPA' ? 'MAPA' : s;
  }

  tamanho(bytes: number): string {
    return bytes >= 1024 * 1024 ? `${(bytes / (1024 * 1024)).toFixed(1)} MB` : `${Math.max(1, Math.round(bytes / 1024))} KB`;
  }

  riscoClasse(r: string | undefined): string {
    return r ? `risk-${r.toLowerCase().replace(/_/g, '-')}` : '';
  }

  statusClasse(s: string | undefined): string {
    return s ? `status-${s.toLowerCase().replace(/_/g, '-')}` : '';
  }

  evidenciasDe(planoId: string): PlanoEvidencia[] { return this.evidencias()[planoId] ?? []; }
  emAndamentoAba(aba: number): boolean { return !!this.carregandoAba()[aba]; }
  erroDaAba(aba: number): string | null { return this.erroAba()[aba] ?? null; }

  readonly ABA_VALIDACOES = ABA_VALIDACOES;
  readonly ABA_EXIGENCIAS = ABA_EXIGENCIAS;
  readonly ABA_RESTRICOES = ABA_RESTRICOES;
  readonly ABA_PLANOS = ABA_PLANOS;
  readonly ABA_TIMELINE = ABA_TIMELINE;
  readonly ABA_DOCUMENTOS = ABA_DOCUMENTOS;
}
