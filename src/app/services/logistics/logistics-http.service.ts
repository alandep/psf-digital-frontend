import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, throwError } from 'rxjs';
import { catchError, map } from 'rxjs/operators';
import { ILogisticsService } from './logistics-service.interface';
import { environment } from '../../../environments/environment';
import {
  Arquivo,
  ArquivoDownload,
  AuditoriaPagina,
  ContainerInput,
  DocumentacaoDetalhe,
  DocumentacaoInput,
  Embarque,
  EmbarqueFinanceiroAtualizacao,
  EmbarqueFinanceiroConvertido,
  EmbarqueIaAutomacao,
  EmbarqueInput,
  EmbarqueLista,
  EmbarqueListaFiltros,
  GerarDocumentosResultado,
  IaResumo,
  LogisticsDashboard,
  OcrResultado,
  OpcaoReferencia,
  ShipmentStatus,
  StatusOficial
} from '../../../types/embarque';

type ApiError = Error & { code?: string; correlationId?: string; status?: number; errors?: unknown };

/**
 * Converte o erro normalizado pelo errorInterceptor ({message, code, correlationId, status})
 * em mensagem pt-BR com o correlationId do envelope. Preserva code/status/correlationId.
 */
export function embarqueErrorMessage(err: unknown): string {
  const e = (err ?? {}) as Partial<ApiError>;
  let base: string;
  switch (e.status) {
    case 0: base = 'Não foi possível conectar ao servidor.'; break;
    case 401: base = 'Sessão expirada. Faça login novamente.'; break;
    case 403: base = 'Você não tem permissão para esta ação.'; break;
    case 404: base = 'Embarque não encontrado.'; break;
    case 409: base = e.message || 'Conflito: o registro foi alterado ou já existe.'; break;
    case 422: base = e.message || 'Dados inválidos.'; break;
    default:
      base = e.status != null && e.status >= 500
        ? 'Erro interno no servidor. Tente novamente em instantes.'
        : e.message || 'Ocorreu um erro inesperado.';
  }
  return e.correlationId ? `${base} (código de correlação: ${e.correlationId})` : base;
}

function mapError<T>() {
  return catchError<T, Observable<never>>((err: unknown) => {
    const src = (err ?? {}) as Partial<ApiError>;
    const out = new Error(embarqueErrorMessage(err)) as ApiError;
    out.code = src.code;
    out.correlationId = src.correlationId;
    out.status = src.status;
    out.errors = src.errors;
    return throwError(() => out);
  });
}

// Gateway HTTP do módulo de embarques (/bff/logistica/embarques). Cookies de sessão e
// o header X-XSRF-TOKEN (escritas) são anexados pelos interceptors globais
// (credentialsInterceptor/csrfInterceptor). Sem fallback para mock.
@Injectable({
  providedIn: 'root'
})
export class LogisticsHttpService implements ILogisticsService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/logistica/embarques`;

  private params(filtros?: EmbarqueListaFiltros): HttpParams {
    let p = new HttpParams();
    if (!filtros) {
      return p;
    }
    for (const [k, v] of Object.entries(filtros)) {
      if (v !== undefined && v !== null && v !== '') {
        p = p.set(k, String(v));
      }
    }
    return p;
  }

  // --- Lista, resumo, alertas e dashboard ---
  listarEmbarques(filtros?: EmbarqueListaFiltros): Observable<EmbarqueLista> {
    return this.http.get<EmbarqueLista>(this.api, { params: this.params(filtros) }).pipe(mapError());
  }

  getEmbarques(filtros?: EmbarqueListaFiltros): Observable<Embarque[]> {
    return this.listarEmbarques({ size: 100, ...filtros }).pipe(map((l) => l.items ?? []));
  }

  getDashboard(): Observable<LogisticsDashboard> {
    return this.http.get<LogisticsDashboard>(`${this.api}/dashboard`).pipe(mapError());
  }

  // --- Opções de combos ---
  private opcoes(path: string): Observable<OpcaoReferencia[]> {
    return this.http.get<OpcaoReferencia[]>(`${this.api}/opcoes/${path}`).pipe(mapError());
  }
  opcoesExportadores(): Observable<OpcaoReferencia[]> { return this.opcoes('exportadores'); }
  opcoesImportadores(): Observable<OpcaoReferencia[]> { return this.opcoes('importadores'); }
  opcoesCommodities(): Observable<OpcaoReferencia[]> { return this.opcoes('commodities'); }
  opcoesPortos(): Observable<OpcaoReferencia[]> { return this.opcoes('portos'); }
  opcoesNavios(): Observable<OpcaoReferencia[]> { return this.opcoes('navios'); }
  opcoesTransportadoras(): Observable<OpcaoReferencia[]> { return this.opcoes('transportadoras'); }
  opcoesContratos(): Observable<OpcaoReferencia[]> { return this.opcoes('contratos'); }

  // --- CRUD ---
  getEmbarqueById(id: string): Observable<Embarque> {
    return this.http.get<Embarque>(`${this.api}/${id}`).pipe(mapError());
  }

  createEmbarque(input: EmbarqueInput): Observable<Embarque> {
    return this.http.post<Embarque>(this.api, input).pipe(mapError());
  }

  updateEmbarque(id: string, input: EmbarqueInput): Observable<Embarque> {
    return this.http.put<Embarque>(`${this.api}/${id}`, input).pipe(mapError());
  }

  deleteEmbarque(id: string): Observable<void> {
    return this.http.delete<void>(`${this.api}/${id}`).pipe(mapError());
  }

  // --- Containers e transições ---
  adicionarContainer(id: string, input: ContainerInput): Observable<Embarque> {
    return this.http.post<Embarque>(`${this.api}/${id}/containers`, input).pipe(mapError());
  }

  removerContainer(id: string, containerId: string): Observable<Embarque> {
    return this.http.delete<Embarque>(`${this.api}/${id}/containers/${containerId}`).pipe(mapError());
  }

  transicionar(id: string, destino: ShipmentStatus): Observable<Embarque> {
    return this.http.post<Embarque>(`${this.api}/${id}/transicoes`, { destino }).pipe(mapError());
  }

  // --- Financeiro ---
  getFinanceiro(id: string, data?: string): Observable<EmbarqueFinanceiroConvertido> {
    const params = data ? new HttpParams().set('data', data) : new HttpParams();
    return this.http.get<EmbarqueFinanceiroConvertido>(`${this.api}/${id}/financeiro`, { params }).pipe(mapError());
  }

  atualizarFinanceiro(id: string, input: EmbarqueFinanceiroAtualizacao): Observable<EmbarqueFinanceiroConvertido> {
    return this.http.put<EmbarqueFinanceiroConvertido>(`${this.api}/${id}/financeiro`, input).pipe(mapError());
  }

  // --- Documentação ---
  getDocumentacao(id: string): Observable<DocumentacaoDetalhe> {
    return this.http.get<DocumentacaoDetalhe>(`${this.api}/${id}/documentacao`).pipe(mapError());
  }

  vincularDocumentacao(id: string, input: DocumentacaoInput): Observable<DocumentacaoDetalhe> {
    return this.http.put<DocumentacaoDetalhe>(`${this.api}/${id}/documentacao`, input).pipe(mapError());
  }

  gerarDocumentos(id: string): Observable<GerarDocumentosResultado> {
    return this.http.post<GerarDocumentosResultado>(`${this.api}/${id}/gerar-documentos`, {}).pipe(mapError());
  }

  // --- Status regulatório ---
  getStatusOficial(id: string): Observable<StatusOficial> {
    return this.http.get<StatusOficial>(`${this.api}/${id}/status-oficial`).pipe(mapError());
  }

  // --- Arquivos e OCR ---
  anexarArquivo(id: string, docKind: string, file: File): Observable<Arquivo> {
    const form = new FormData();
    form.append('docKind', docKind);
    form.append('file', file, file.name);
    return this.http.post<Arquivo>(`${this.api}/${id}/arquivos`, form).pipe(mapError());
  }

  listarArquivos(id: string): Observable<Arquivo[]> {
    return this.http.get<Arquivo[]>(`${this.api}/${id}/arquivos`).pipe(mapError());
  }

  downloadArquivo(id: string, arquivoId: string): Observable<ArquivoDownload> {
    return this.http.get<ArquivoDownload>(`${this.api}/${id}/arquivos/${arquivoId}/download`).pipe(mapError());
  }

  executarOcr(id: string, arquivoId: string): Observable<OcrResultado> {
    return this.http.post<OcrResultado>(`${this.api}/${id}/arquivos/${arquivoId}/ocr`, {}).pipe(mapError());
  }

  aplicarOcr(id: string, arquivoId: string, campos: string[]): Observable<Embarque> {
    return this.http
      .post<Embarque>(`${this.api}/${id}/arquivos/${arquivoId}/ocr/aplicar`, { campos })
      .pipe(mapError());
  }

  // --- IA & Automação ---
  getIa(id: string): Observable<EmbarqueIaAutomacao> {
    return this.http.get<EmbarqueIaAutomacao>(`${this.api}/${id}/ia`).pipe(mapError());
  }

  gerarResumoIa(id: string): Observable<IaResumo> {
    return this.http.post<IaResumo>(`${this.api}/${id}/ia/resumo`, {}).pipe(mapError());
  }

  // --- Auditoria ---
  listarAuditoria(id: string, page?: number, size?: number): Observable<AuditoriaPagina> {
    let params = new HttpParams();
    if (page != null) { params = params.set('page', String(page)); }
    if (size != null) { params = params.set('size', String(size)); }
    return this.http.get<AuditoriaPagina>(`${this.api}/${id}/auditoria`, { params }).pipe(mapError());
  }

  exportarAuditoriaCsv(id: string): Observable<Blob> {
    return this.http.get(`${this.api}/${id}/auditoria.csv`, { responseType: 'blob' }).pipe(mapError());
  }

  // --- Relatórios ---
  exportarRelatorioCsv(filtros?: EmbarqueListaFiltros): Observable<Blob> {
    return this.http
      .get(`${this.api}/relatorio.csv`, { params: this.params(this.semPaginacao(filtros)), responseType: 'blob' })
      .pipe(mapError());
  }

  exportarRelatorioPdf(filtros?: EmbarqueListaFiltros): Observable<Blob> {
    return this.http
      .get(`${this.api}/relatorio.pdf`, { params: this.params(this.semPaginacao(filtros)), responseType: 'blob' })
      .pipe(mapError());
  }

  private semPaginacao(filtros?: EmbarqueListaFiltros): EmbarqueListaFiltros | undefined {
    if (!filtros) {
      return undefined;
    }
    const { page: _page, size: _size, ...resto } = filtros;
    return resto;
  }
}
