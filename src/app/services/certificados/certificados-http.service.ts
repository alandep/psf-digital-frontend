import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams, HttpResponse } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { environment } from '../../../environments/environment';
import { filenameFromDisposition } from '../due/due-http.service';
import { ICertificadosService } from './certificados-service.interface';
import {
  CertificadoAIInsights, CertificadoDocumento, CertificadoDownload, CertificadoExportacao, CertificadoFilters,
  CertificadoMetrics, CertificadoOptions, CertificadoRelatedDocRequest, CertificadoRequirement,
  CertificadoStatusChangeRequest, CertificadoTimelineEvent, CertificadoUploadResponse, CertificadoValidation,
  CertificadoWriteRequest
} from '../../../types/certificados-exportacao';

/** Cliente do BFF /bff/certificados (contrato docs/certificados-contract.md). */
@Injectable({ providedIn: 'root' })
export class CertificadosHttpService implements ICertificadosService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/certificados`;

  private params(f?: CertificadoFilters): HttpParams {
    let p = new HttpParams();
    if (!f) return p;
    for (const [k, v] of Object.entries(f)) {
      if (v !== null && v !== undefined && String(v).trim() !== '') p = p.set(k, String(v).trim());
    }
    return p;
  }

  private download(url: string, fallback: string, params?: HttpParams): Observable<CertificadoDownload> {
    return this.http.get(url, { params, observe: 'response', responseType: 'blob' }).pipe(
      map((r: HttpResponse<Blob>) => ({
        blob: r.body as Blob,
        filename: filenameFromDisposition(r.headers.get('Content-Disposition'), fallback)
      }))
    );
  }

  listar(filtros?: CertificadoFilters): Observable<CertificadoExportacao[]> {
    return this.http.get<CertificadoExportacao[]>(this.api, { params: this.params(filtros) });
  }
  metricas(): Observable<CertificadoMetrics> { return this.http.get<CertificadoMetrics>(`${this.api}/metricas`); }
  opcoes(): Observable<CertificadoOptions> { return this.http.get<CertificadoOptions>(`${this.api}/opcoes`); }
  criar(body: CertificadoWriteRequest): Observable<CertificadoExportacao> {
    return this.http.post<CertificadoExportacao>(this.api, body);
  }
  obter(id: string): Observable<CertificadoExportacao> {
    return this.http.get<CertificadoExportacao>(`${this.api}/${id}`);
  }
  atualizar(id: string, body: CertificadoWriteRequest): Observable<CertificadoExportacao> {
    return this.http.put<CertificadoExportacao>(`${this.api}/${id}`, body);
  }
  validacoes(id: string): Observable<CertificadoValidation[]> {
    return this.http.get<CertificadoValidation[]>(`${this.api}/${id}/validacoes`);
  }
  timeline(id: string): Observable<CertificadoTimelineEvent[]> {
    return this.http.get<CertificadoTimelineEvent[]>(`${this.api}/${id}/timeline`);
  }
  documentos(id: string): Observable<CertificadoDocumento[]> {
    return this.http.get<CertificadoDocumento[]>(`${this.api}/${id}/documentos`);
  }
  exigencias(id: string): Observable<CertificadoRequirement[]> {
    return this.http.get<CertificadoRequirement[]>(`${this.api}/${id}/exigencias`);
  }
  validar(id: string): Observable<CertificadoExportacao> {
    return this.http.post<CertificadoExportacao>(`${this.api}/${id}/validar`, {});
  }
  mudarStatus(id: string, body: CertificadoStatusChangeRequest): Observable<CertificadoExportacao> {
    return this.http.post<CertificadoExportacao>(`${this.api}/${id}/status`, body);
  }
  renovar(id: string): Observable<CertificadoExportacao> {
    return this.http.post<CertificadoExportacao>(`${this.api}/${id}/renovar`, {});
  }
  enviarArquivo(id: string, file: File): Observable<CertificadoUploadResponse> {
    const form = new FormData();
    form.append('file', file, file.name);
    return this.http.post<CertificadoUploadResponse>(`${this.api}/${id}/arquivo`, form);
  }
  aplicarSugestoes(id: string, campos: string[]): Observable<CertificadoExportacao> {
    return this.http.post<CertificadoExportacao>(`${this.api}/${id}/aplicar-sugestoes`, { campos });
  }
  baixarArquivo(id: string): Observable<CertificadoDownload> {
    return this.download(`${this.api}/${id}/arquivo/download`, `certificado-${id}`);
  }
  vincularDocumento(id: string, body: CertificadoRelatedDocRequest): Observable<CertificadoDocumento> {
    return this.http.post<CertificadoDocumento>(`${this.api}/${id}/documentos`, body);
  }
  removerDocumento(id: string, docId: string): Observable<void> {
    return this.http.delete<void>(`${this.api}/${id}/documentos/${docId}`);
  }
  insights(id: string): Observable<CertificadoAIInsights> {
    return this.http.get<CertificadoAIInsights>(`${this.api}/${id}/ia/insights`);
  }
  gerarInsights(id: string): Observable<CertificadoAIInsights> {
    return this.http.post<CertificadoAIInsights>(`${this.api}/${id}/ia/insights`, {});
  }
  pdf(id: string): Observable<CertificadoDownload> {
    return this.download(`${this.api}/${id}/pdf`, `certificado-${id}.pdf`);
  }
  relatorioPdf(filtros?: CertificadoFilters): Observable<CertificadoDownload> {
    return this.download(`${this.api}/relatorio.pdf`, 'certificados-relatorio.pdf', this.params(filtros));
  }
}
