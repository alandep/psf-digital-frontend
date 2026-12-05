import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, catchError, map, shareReplay, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  ExigenciaPais,
  ExportacaoBloqueada,
  LicencaDetalhe,
  LicencaEntrada,
  LicencaKpis,
  LicencaPagina,
  LicencaStatus,
  LicencaTipo,
  PlanoAcao,
  PlanoAcaoPrioridade,
  PlanoAcaoStatus,
  Restricao,
  RestricaoSeveridade,
  RestricaoTipo,
  Risco,
  SincronizacaoResumo,
  TimelineEvento,
  ValidacaoExportacao,
  Verificacao,
} from '../../../types/licencas';
import { ReferenciasHttpService } from '../referencias/referencias-http.service';
import { RefOption } from '../referencias/referencias.types';

type ErroNormalizado = Error & { code?: string; correlationId?: string; status?: number; errors?: unknown };

/** Filtros da lista, dos KPIs e do PDF (E lógico). Datas em `aaaa-MM-dd`. */
export interface LicencaFiltro {
  q?: string;
  tipo?: LicencaTipo | '';
  status?: LicencaStatus | '';
  orgaoId?: string;
  pais?: string;
  risco?: Risco | '';
  validadeInicio?: string | null;
  validadeFim?: string | null;
}

/** Item de GET /bff/compliance/licencas/opcoes/* . */
export interface LicencaOpcao { id: string; nome: string; codigo?: string | null; }

/** Dados da exportação usados para preencher e travar campos da licença (GET /bff/exportacoes/{id}). */
export interface ExportacaoVinculo { destinationCountry?: string; productId?: string; }
export type LicencaOpcaoTipo = 'empresas' | 'produtos' | 'responsaveis' | 'exportacoes' | 'contratos';

/** Anexo da licença (GET/POST /{id}/documentos). */
export type OcrStatus = 'NAO_EXECUTADO' | 'CONCLUIDO' | 'FALHA' | 'SEM_FRANQUIA';
export interface LicencaDocumento {
  id: string;
  licenseId: string;
  fileName: string;
  contentType: string;
  sizeBytes: number;
  ocrStatus: OcrStatus;
  uploadedBy?: string;
  uploadedAt: string;
}

export interface OcrSugestao {
  field: string;
  currentValue?: string;
  suggestedValue?: string;
  confidence?: number;
}

export interface OcrResultado {
  documentId: string;
  ocrStatus: OcrStatus;
  score?: number;
  needsReview?: boolean;
  discrepancies: string[];
  suggestions: OcrSugestao[];
}

export interface DocumentoDownload { url: string; expiresAt: string; }

export type CampoSugestao =
  | 'officialNumber' | 'regulatoryBodyId' | 'productId' | 'destinationCountryCode' | 'issueDate' | 'expiryDate';

export interface LicencaIa {
  summary?: string;
  suggestions: string[];
  model?: string;
  generatedAt?: string;
  cached?: boolean;
  /** Trechos descartados pela guarda de IA (0 = nenhum). */
  discarded?: number;
}

export interface PlanoAcaoEntrada {
  title: string;
  description?: string;
  responsibleId: string;
  dueDate: string;
  priority: PlanoAcaoPrioridade;
  status: PlanoAcaoStatus;
  /** Obrigatório apenas no PUT. */
  version?: number;
}

export interface PlanoEvidencia {
  id: string;
  fileName: string;
  contentType?: string;
  sizeBytes?: number;
  uploadedBy?: string;
  uploadedAt?: string;
}

export interface RestricaoEntrada {
  countryCode: string;
  productId: string;
  type: RestricaoTipo;
  severity: RestricaoSeveridade;
  description: string;
  startDate: string;
  endDate?: string | null;
  source: string;
  sourceUrl?: string;
}

/** Mensagem pt-BR com o correlationId (quando existir). O errorInterceptor já normaliza o erro HTTP. */
export function mensagemErroLicenca(err: unknown): string {
  const e = err as Partial<ErroNormalizado> | null;
  let base: string;
  switch (e?.status) {
    case 0: base = 'Sem conexão com o servidor. Verifique sua rede e tente novamente.'; break;
    case 403: base = 'Você não tem permissão para esta ação em Licenças.'; break;
    case 404: base = 'Licença não encontrada.'; break;
    case 409: base = e?.message || 'Conflito: o registro foi alterado ou a operação não é permitida no estado atual.'; break;
    default: base = e?.message || 'Ocorreu um erro inesperado.';
  }
  return e?.correlationId && !base.includes(e.correlationId)
    ? `${base} (código de correlação: ${e.correlationId})`
    : base;
}

/** Cliente HTTP real de /bff/compliance/licencas (contrato: docs/licencas-contract.md). Sem mock. */
@Injectable({ providedIn: 'root' })
export class LicencasHttpService {
  private readonly http = inject(HttpClient);
  private readonly referencias = inject(ReferenciasHttpService);
  private readonly api = `${environment.bffBaseUrl}/bff/compliance/licencas`;
  private readonly apiRestricoes = `${environment.bffBaseUrl}/bff/compliance/restricoes`;
  private readonly apiExportacoes = `${environment.bffBaseUrl}/bff/exportacoes`;
  private readonly apiReferencias = `${environment.bffBaseUrl}/bff/referencias`;
  private orgaos$?: Observable<RefOption[]>;

  // --- Lista e indicadores ---

  listar(filtro: LicencaFiltro = {}, page = 0, size = 20): Observable<LicencaPagina> {
    const params = this.params(filtro).set('page', String(page)).set('size', String(size));
    return this.http.get<LicencaPagina>(this.api, { params }).pipe(catchError((e) => this.falha(e)));
  }

  kpis(filtro: LicencaFiltro = {}): Observable<LicencaKpis> {
    return this.http.get<LicencaKpis>(`${this.api}/kpis`, { params: this.params(filtro) })
      .pipe(catchError((e) => this.falha(e)));
  }

  exportacoesBloqueadas(): Observable<ExportacaoBloqueada[]> {
    return this.http.get<ExportacaoBloqueada[]>(`${this.api}/exportacoes-bloqueadas`)
      .pipe(catchError((e) => this.falha(e)));
  }

  relatorioPdf(filtro: LicencaFiltro = {}): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.pdf`, { params: this.params(filtro), responseType: 'blob' })
      .pipe(catchError((e) => this.falha(e)));
  }

  // --- Detalhe e abas ---

  obter(id: string): Observable<LicencaDetalhe> {
    return this.get<LicencaDetalhe>(this.url(id));
  }

  validacoes(id: string): Observable<Verificacao[]> {
    return this.get<Verificacao[]>(`${this.url(id)}/validacoes`);
  }

  exigencias(id: string): Observable<ExigenciaPais[]> {
    return this.get<ExigenciaPais[]>(`${this.url(id)}/exigencias`);
  }

  restricoesDaLicenca(id: string): Observable<Restricao[]> {
    return this.get<Restricao[]>(`${this.url(id)}/restricoes`);
  }

  timeline(id: string, page = 0): Observable<TimelineEvento[]> {
    const params = new HttpParams().set('page', String(page));
    return this.http.get<TimelineEvento[]>(`${this.url(id)}/timeline`, { params }).pipe(catchError((e) => this.falha(e)));
  }

  ia(id: string): Observable<LicencaIa> {
    return this.get<LicencaIa>(`${this.url(id)}/ia`);
  }

  // --- Cadastro, edição e ciclo de vida ---

  criar(req: LicencaEntrada): Observable<LicencaDetalhe> {
    return this.http.post<LicencaDetalhe>(this.api, req).pipe(catchError((e) => this.falha(e)));
  }

  /** `req.version` é obrigatório (controle otimista). */
  atualizar(id: string, req: LicencaEntrada): Observable<LicencaDetalhe> {
    return this.http.put<LicencaDetalhe>(this.url(id), req).pipe(catchError((e) => this.falha(e)));
  }

  /** `expiryDate` em `aaaa-MM-dd`; deve ser posterior à validade atual. */
  renovar(id: string, expiryDate: string): Observable<LicencaDetalhe> {
    return this.post<LicencaDetalhe>(`${this.url(id)}/renovar`, { expiryDate });
  }

  suspender(id: string, reason: string): Observable<LicencaDetalhe> {
    return this.post<LicencaDetalhe>(`${this.url(id)}/suspender`, { reason });
  }

  cancelar(id: string, reason: string): Observable<LicencaDetalhe> {
    return this.post<LicencaDetalhe>(`${this.url(id)}/cancelar`, { reason });
  }

  // --- Validação e sincronização ---

  validar(id: string): Observable<Verificacao[]> {
    return this.post<Verificacao[]>(`${this.url(id)}/validar`, {});
  }

  validarExportacao(exportId: string): Observable<ValidacaoExportacao> {
    return this.post<ValidacaoExportacao>(`${this.api}/validar-exportacao`, { exportId });
  }

  sincronizar(): Observable<SincronizacaoResumo> {
    return this.post<SincronizacaoResumo>(`${this.api}/sincronizar`, {});
  }

  // --- Restrições (painel e cadastro) ---

  restricoes(): Observable<Restricao[]> {
    return this.get<Restricao[]>(this.apiRestricoes);
  }

  criarRestricao(req: RestricaoEntrada): Observable<Restricao> {
    return this.post<Restricao>(this.apiRestricoes, req);
  }

  encerrarRestricao(id: string): Observable<Restricao> {
    return this.post<Restricao>(`${this.apiRestricoes}/${encodeURIComponent(id)}/encerrar`, {});
  }

  // --- Planos de ação e evidências ---

  planosAcao(id: string): Observable<PlanoAcao[]> {
    return this.get<PlanoAcao[]>(`${this.url(id)}/planos-acao`);
  }

  criarPlanoAcao(id: string, req: PlanoAcaoEntrada): Observable<PlanoAcao> {
    return this.post<PlanoAcao>(`${this.url(id)}/planos-acao`, req);
  }

  atualizarPlanoAcao(id: string, planoId: string, req: PlanoAcaoEntrada): Observable<PlanoAcao> {
    return this.http.put<PlanoAcao>(`${this.url(id)}/planos-acao/${encodeURIComponent(planoId)}`, req)
      .pipe(catchError((e) => this.falha(e)));
  }

  evidencias(id: string, planoId: string): Observable<PlanoEvidencia[]> {
    return this.get<PlanoEvidencia[]>(`${this.url(id)}/planos-acao/${encodeURIComponent(planoId)}/evidencias`);
  }

  anexarEvidencia(id: string, planoId: string, file: File): Observable<PlanoEvidencia> {
    const body = new FormData();
    body.append('file', file, file.name);
    return this.post<PlanoEvidencia>(`${this.url(id)}/planos-acao/${encodeURIComponent(planoId)}/evidencias`, body);
  }

  // --- Anexos, OCR e IA ---

  documentos(id: string): Observable<LicencaDocumento[]> {
    return this.get<LicencaDocumento[]>(`${this.url(id)}/documentos`);
  }

  anexarDocumento(id: string, file: File): Observable<LicencaDocumento> {
    const body = new FormData();
    body.append('file', file, file.name);
    return this.post<LicencaDocumento>(`${this.url(id)}/documentos`, body);
  }

  /** URL assinada do anexo. */
  downloadDocumento(id: string, docId: string): Observable<DocumentoDownload> {
    return this.get<DocumentoDownload>(`${this.url(id)}/documentos/${encodeURIComponent(docId)}/download`);
  }

  executarOcr(id: string, docId: string): Observable<OcrResultado> {
    return this.post<OcrResultado>(`${this.url(id)}/documentos/${encodeURIComponent(docId)}/ocr`, {});
  }

  /** Aplica somente os campos sugeridos pelo OCR. */
  aplicarSugestao(id: string, docId: string, fields: CampoSugestao[]): Observable<LicencaDetalhe> {
    return this.post<LicencaDetalhe>(`${this.url(id)}/documentos/${encodeURIComponent(docId)}/aplicar-sugestao`, { fields });
  }

  // --- Opções de combo ---

  /** Empresas, produtos, responsáveis, exportações e contratos: `value` = id, `nome` = texto exibido. */
  opcoes(tipo: LicencaOpcaoTipo): Observable<RefOption[]> {
    return this.http.get<LicencaOpcao[]>(`${this.api}/opcoes/${tipo}`).pipe(
      map((l) => (l ?? []).map((o) => ({ value: o.id, nome: o.nome, codigo: o.codigo ?? null }))),
      catchError((e) => this.falha(e)),
    );
  }

  /** Produto e país da exportação vinculada (somente leitura no formulário da licença). */
  exportacaoVinculo(exportId: string): Observable<ExportacaoVinculo> {
    return this.http
      .get<{ destinationCountry?: string; itens?: { productId?: string }[] }>(`${this.apiExportacoes}/${encodeURIComponent(exportId)}`)
      .pipe(
        map((v) => ({ destinationCountry: v.destinationCountry, productId: v.itens?.find((i) => !!i.productId)?.productId })),
        catchError((e) => this.falha(e)),
      );
  }

  empresas(): Observable<RefOption[]> { return this.opcoes('empresas'); }
  produtos(): Observable<RefOption[]> { return this.opcoes('produtos'); }
  responsaveis(): Observable<RefOption[]> { return this.opcoes('responsaveis'); }
  exportacoes(): Observable<RefOption[]> { return this.opcoes('exportacoes'); }
  contratos(): Observable<RefOption[]> { return this.opcoes('contratos'); }

  /** Países (value = ISO alpha-2, como o contrato espera em `pais` e `destinationCountryCode`). */
  paises(): Observable<RefOption[]> {
    return this.referencias.paises().pipe(
      map((l) => l.filter((p) => !!p.codigo).map((p) => ({ value: p.codigo as string, nome: p.nome, codigo: p.codigo }))),
      catchError((e) => this.falha(e)),
    );
  }

  /** Órgãos reguladores (value = id do órgão, codigo = sigla). */
  orgaosReguladores(): Observable<RefOption[]> {
    if (!this.orgaos$) {
      this.orgaos$ = this.http.get<RefOption[]>(`${this.apiReferencias}/orgaos-reguladores`).pipe(
        map((l) => l ?? []),
        shareReplay({ bufferSize: 1, refCount: false }),
      );
    }
    return this.orgaos$.pipe(
      catchError((e) => {
        this.orgaos$ = undefined; // falha não fica em cache
        return this.falha(e);
      }),
    );
  }

  // --- Internos ---

  private get<T>(url: string): Observable<T> {
    return this.http.get<T>(url).pipe(catchError((e) => this.falha(e)));
  }

  private post<T>(url: string, body: unknown): Observable<T> {
    return this.http.post<T>(url, body).pipe(catchError((e) => this.falha(e)));
  }

  private url(id: string): string {
    return `${this.api}/${encodeURIComponent(id)}`;
  }

  private params(f: LicencaFiltro): HttpParams {
    let p = new HttpParams();
    const set = (k: string, v: string | null | undefined) => {
      if (v !== undefined && v !== null && v.trim() !== '') p = p.set(k, v.trim());
    };
    set('q', f.q);
    set('tipo', f.tipo);
    set('status', f.status);
    set('orgaoId', f.orgaoId);
    set('pais', f.pais);
    set('risco', f.risco);
    set('validadeInicio', f.validadeInicio);
    set('validadeFim', f.validadeFim);
    return p;
  }

  private falha(err: unknown): Observable<never> {
    const e = err as ErroNormalizado;
    if (e instanceof Error) {
      const n = new Error(mensagemErroLicenca(e)) as ErroNormalizado;
      n.code = e.code;
      n.correlationId = e.correlationId;
      n.status = e.status;
      n.errors = e.errors;
      return throwError(() => n);
    }
    return throwError(() => err);
  }
}
