import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams, HttpResponse } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { environment } from '../../../environments/environment';
import { IDueService } from './due-service.interface';
import {
  DUE, DueAIInsights, DueAttribute, DueAuditEntry, DueCreateRequest, DueDocType, DueDocument,
  DueDownload, DueFilters, DueMetrics, DueOptions, DueProduct, DueStatusChangeRequest,
  DueTimelineEvent, DueUpdateRequest, DueUploadResponse, DueValidation
} from '../../../types/due';

/** Extrai o nome do arquivo do header Content-Disposition. */
export function filenameFromDisposition(header: string | null, fallback: string): string {
  if (!header) return fallback;
  const star = /filename\*=(?:UTF-8'')?([^;]+)/i.exec(header);
  if (star) {
    try { return decodeURIComponent(star[1].trim().replace(/^"|"$/g, '')); } catch { /* usa o próximo */ }
  }
  const plain = /filename="?([^";]+)"?/i.exec(header);
  return plain ? plain[1].trim() : fallback;
}

/** Cliente do BFF /bff/due (contrato docs/due-contract.md). */
@Injectable({ providedIn: 'root' })
export class DueHttpService implements IDueService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/due`;

  private params(f?: DueFilters): HttpParams {
    let p = new HttpParams();
    if (!f) return p;
    for (const [k, v] of Object.entries(f)) {
      if (v !== null && v !== undefined && String(v).trim() !== '') p = p.set(k, String(v).trim());
    }
    return p;
  }

  private download(url: string, fallback: string, params?: HttpParams): Observable<DueDownload> {
    return this.http.get(url, { params, observe: 'response', responseType: 'blob' }).pipe(
      map((r: HttpResponse<Blob>) => ({
        blob: r.body as Blob,
        filename: filenameFromDisposition(r.headers.get('Content-Disposition'), fallback)
      }))
    );
  }

  listar(filtros?: DueFilters): Observable<DUE[]> {
    return this.http.get<DUE[]>(`${this.api}`, { params: this.params(filtros) });
  }
  metricas(): Observable<DueMetrics> { return this.http.get<DueMetrics>(`${this.api}/metricas`); }
  opcoes(): Observable<DueOptions> { return this.http.get<DueOptions>(`${this.api}/opcoes`); }
  criar(body: DueCreateRequest = {}): Observable<DUE> { return this.http.post<DUE>(`${this.api}`, body); }
  criarDaExportacao(exportId: string): Observable<DUE> {
    return this.http.post<DUE>(`${this.api}/da-exportacao/${encodeURIComponent(exportId)}`, {});
  }
  obter(id: string): Observable<DUE> { return this.http.get<DUE>(`${this.api}/${id}`); }
  atualizar(id: string, body: DueUpdateRequest): Observable<DUE> {
    return this.http.put<DUE>(`${this.api}/${id}`, body);
  }
  itens(id: string): Observable<DueProduct[]> { return this.http.get<DueProduct[]>(`${this.api}/${id}/itens`); }
  salvarItens(id: string, itens: DueProduct[]): Observable<DueProduct[]> {
    return this.http.put<DueProduct[]>(`${this.api}/${id}/itens`, itens);
  }
  atributos(id: string): Observable<DueAttribute[]> {
    return this.http.get<DueAttribute[]>(`${this.api}/${id}/atributos`);
  }
  salvarAtributos(id: string, atributos: DueAttribute[]): Observable<DueAttribute[]> {
    return this.http.put<DueAttribute[]>(`${this.api}/${id}/atributos`, atributos);
  }
  sugerirAtributosIa(id: string): Observable<DueAttribute[]> {
    return this.http.post<DueAttribute[]>(`${this.api}/${id}/ia/atributos`, {});
  }
  documentos(id: string): Observable<DueDocument[]> {
    return this.http.get<DueDocument[]>(`${this.api}/${id}/documentos`);
  }
  enviarDocumento(id: string, file: File, docType: DueDocType): Observable<DueUploadResponse> {
    const form = new FormData();
    form.append('file', file, file.name);
    form.append('docType', docType);
    return this.http.post<DueUploadResponse>(`${this.api}/${id}/documentos`, form);
  }
  aplicarSugestoes(id: string, campos: string[]): Observable<DUE> {
    return this.http.post<DUE>(`${this.api}/${id}/aplicar-sugestoes`, { campos });
  }
  downloadDocumento(id: string, docId: string): Observable<{ url: string }> {
    return this.http.get<{ url: string }>(`${this.api}/${id}/documentos/${docId}/download`);
  }
  validacoes(id: string): Observable<DueValidation[]> {
    return this.http.get<DueValidation[]>(`${this.api}/${id}/validacoes`);
  }
  timeline(id: string): Observable<DueTimelineEvent[]> {
    return this.http.get<DueTimelineEvent[]>(`${this.api}/${id}/timeline`);
  }
  auditoria(id: string): Observable<DueAuditEntry[]> {
    return this.http.get<DueAuditEntry[]>(`${this.api}/${id}/auditoria`);
  }
  alterarStatus(id: string, body: DueStatusChangeRequest): Observable<DUE> {
    return this.http.post<DUE>(`${this.api}/${id}/status`, body);
  }
  insights(id: string): Observable<DueAIInsights> {
    return this.http.get<DueAIInsights>(`${this.api}/${id}/ia/insights`);
  }
  gerarInsights(id: string): Observable<DueAIInsights> {
    return this.http.post<DueAIInsights>(`${this.api}/${id}/ia/insights`, {});
  }
  sincronizarSiscomex(id: string, numeroOficial?: string): Observable<DUE> {
    return this.http.post<DUE>(`${this.api}/${id}/siscomex/sincronizar`, numeroOficial ? { numeroOficial } : {});
  }
  pdf(id: string): Observable<DueDownload> { return this.download(`${this.api}/${id}/pdf`, `due-${id}.pdf`); }
  xml(id: string): Observable<DueDownload> { return this.download(`${this.api}/${id}/xml`, `due-${id}.xml`); }
  relatorioPdf(filtros?: DueFilters): Observable<DueDownload> {
    return this.download(`${this.api}/relatorio.pdf`, 'due-relatorio.pdf', this.params(filtros));
  }
}
