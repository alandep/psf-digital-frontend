import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams, HttpResponse } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { environment } from '../../../environments/environment';
import { filenameFromDisposition } from '../due/due-http.service';
import { IReService } from './re-service.interface';
import {
  REAIInsights, REConvertResult, REDivergence, REDocument, REDownload, REFilters, REImportResult, REMetrics,
  REOptions, REProduct, RETimelineEvent, REWriteRequest, RegistroExportacao
} from '../../../types/registro-exportacao';

/** Cliente do BFF /bff/re (contrato docs/re-contract.md). */
@Injectable({ providedIn: 'root' })
export class ReHttpService implements IReService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/re`;

  private params(f?: REFilters): HttpParams {
    let p = new HttpParams();
    if (!f) return p;
    for (const [k, v] of Object.entries(f)) {
      if (v !== null && v !== undefined && String(v).trim() !== '') p = p.set(k, String(v).trim());
    }
    return p;
  }

  private download(url: string, fallback: string, params?: HttpParams): Observable<REDownload> {
    return this.http.get(url, { params, observe: 'response', responseType: 'blob' }).pipe(
      map((r: HttpResponse<Blob>) => ({
        blob: r.body as Blob,
        filename: filenameFromDisposition(r.headers.get('Content-Disposition'), fallback)
      }))
    );
  }

  listar(filtros?: REFilters): Observable<RegistroExportacao[]> {
    return this.http.get<RegistroExportacao[]>(this.api, { params: this.params(filtros) });
  }
  metricas(): Observable<REMetrics> { return this.http.get<REMetrics>(`${this.api}/metricas`); }
  opcoes(): Observable<REOptions> { return this.http.get<REOptions>(`${this.api}/opcoes`); }
  modeloCsv(): Observable<REDownload> { return this.download(`${this.api}/importar/modelo`, 're-modelo.csv'); }
  importar(file: File): Observable<REImportResult> {
    const form = new FormData();
    form.append('file', file, file.name);
    return this.http.post<REImportResult>(`${this.api}/importar`, form);
  }
  criar(body: REWriteRequest): Observable<RegistroExportacao> { return this.http.post<RegistroExportacao>(this.api, body); }
  obter(id: string): Observable<RegistroExportacao> { return this.http.get<RegistroExportacao>(`${this.api}/${id}`); }
  atualizar(id: string, body: REWriteRequest): Observable<RegistroExportacao> {
    return this.http.put<RegistroExportacao>(`${this.api}/${id}`, body);
  }
  itens(id: string): Observable<REProduct[]> { return this.http.get<REProduct[]>(`${this.api}/${id}/itens`); }
  documentos(id: string): Observable<REDocument[]> { return this.http.get<REDocument[]>(`${this.api}/${id}/documentos`); }
  divergencias(id: string): Observable<REDivergence[]> {
    return this.http.get<REDivergence[]>(`${this.api}/${id}/divergencias`);
  }
  timeline(id: string): Observable<RETimelineEvent[]> {
    return this.http.get<RETimelineEvent[]>(`${this.api}/${id}/timeline`);
  }
  validar(id: string): Observable<RegistroExportacao> {
    return this.http.post<RegistroExportacao>(`${this.api}/${id}/validar`, {});
  }
  converter(id: string): Observable<REConvertResult> {
    return this.http.post<REConvertResult>(`${this.api}/${id}/converter`, {});
  }
  arquivar(id: string): Observable<RegistroExportacao> {
    return this.http.post<RegistroExportacao>(`${this.api}/${id}/arquivar`, {});
  }
  insights(id: string): Observable<REAIInsights> { return this.http.get<REAIInsights>(`${this.api}/${id}/ia/insights`); }
  gerarInsights(id: string): Observable<REAIInsights> {
    return this.http.post<REAIInsights>(`${this.api}/${id}/ia/insights`, {});
  }
  pdf(id: string): Observable<REDownload> { return this.download(`${this.api}/${id}/pdf`, `re-${id}.pdf`); }
  relatorioPdf(filtros?: REFilters): Observable<REDownload> {
    return this.download(`${this.api}/relatorio.pdf`, 're-relatorio.pdf', this.params(filtros));
  }
}
