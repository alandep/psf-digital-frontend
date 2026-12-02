import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams, HttpResponse } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { environment } from '../../../environments/environment';
import { filenameFromDisposition } from '../due/due-http.service';
import { IBillsOfLadingService } from './bills-of-lading-service.interface';
import {
  BillOfLading, BLAIInsights, BLDocument, BLOption, BLDownload, BLFilters, BLMetrics, BLOptions, BLStatusChangeRequest,
  BLTimelineEvent, BLUploadResponse, BLValidation, BLWriteRequest
} from '../../../types/bill-of-lading';

/** Cliente do BFF /bff/bills-of-lading (contrato docs/bill-of-lading-contract.md). */
@Injectable({ providedIn: 'root' })
export class BillsOfLadingHttpService implements IBillsOfLadingService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/bills-of-lading`;

  private params(f?: BLFilters): HttpParams {
    let p = new HttpParams();
    if (!f) return p;
    for (const [k, v] of Object.entries(f)) {
      if (v !== null && v !== undefined && String(v).trim() !== '') p = p.set(k, String(v).trim());
    }
    return p;
  }

  private download(url: string, fallback: string, params?: HttpParams): Observable<BLDownload> {
    return this.http.get(url, { params, observe: 'response', responseType: 'blob' }).pipe(
      map((r: HttpResponse<Blob>) => ({
        blob: r.body as Blob,
        filename: filenameFromDisposition(r.headers.get('Content-Disposition'), fallback)
      }))
    );
  }

  listar(filtros?: BLFilters): Observable<BillOfLading[]> {
    return this.http.get<BillOfLading[]>(this.api, { params: this.params(filtros) });
  }
  metricas(): Observable<BLMetrics> { return this.http.get<BLMetrics>(`${this.api}/metricas`); }
  /** O backend responde `types/statuses/freightTerms`; aceita também `tipos/status/termosFrete`. */
  opcoes(): Observable<BLOptions> {
    return this.http.get<Record<string, BLOption[] | undefined>>(`${this.api}/opcoes`).pipe(
      map((o) => ({
        tipos: o['tipos'] ?? o['types'] ?? [],
        status: o['status'] ?? o['statuses'] ?? [],
        termosFrete: o['termosFrete'] ?? o['freightTerms'] ?? []
      }))
    );
  }
  criar(): Observable<BillOfLading> { return this.http.post<BillOfLading>(this.api, {}); }
  criarDaInvoice(invoiceId: string): Observable<BillOfLading> {
    return this.http.post<BillOfLading>(`${this.api}/da-invoice/${invoiceId}`, {});
  }
  obter(id: string): Observable<BillOfLading> { return this.http.get<BillOfLading>(`${this.api}/${id}`); }
  atualizar(id: string, body: BLWriteRequest): Observable<BillOfLading> {
    return this.http.put<BillOfLading>(`${this.api}/${id}`, body);
  }
  validacoes(id: string): Observable<BLValidation[]> {
    return this.http.get<BLValidation[]>(`${this.api}/${id}/validacoes`);
  }
  timeline(id: string): Observable<BLTimelineEvent[]> {
    return this.http.get<(BLTimelineEvent & { details?: string | null })[]>(`${this.api}/${id}/timeline`).pipe(
      map((l) => l.map((e) => ({ ...e, observations: e.observations ?? e.details ?? null })))
    );
  }
  documentos(id: string): Observable<BLDocument[]> {
    return this.http.get<BLDocument[]>(`${this.api}/${id}/documentos`);
  }
  validar(id: string): Observable<BillOfLading> { return this.http.post<BillOfLading>(`${this.api}/${id}/validar`, {}); }
  mudarStatus(id: string, body: BLStatusChangeRequest): Observable<BillOfLading> {
    return this.http.post<BillOfLading>(`${this.api}/${id}/status`, body);
  }
  enviarArquivo(id: string, file: File): Observable<BLUploadResponse> {
    const form = new FormData();
    form.append('file', file, file.name);
    return this.http.post<BLUploadResponse>(`${this.api}/${id}/arquivo`, form);
  }
  aplicarSugestoes(id: string, campos: string[]): Observable<BillOfLading> {
    return this.http.post<BillOfLading>(`${this.api}/${id}/aplicar-sugestoes`, { campos });
  }
  baixarArquivo(id: string): Observable<BLDownload> {
    return this.download(`${this.api}/${id}/arquivo/download`, `bill-of-lading-${id}`);
  }
  insights(id: string): Observable<BLAIInsights> {
    return this.http.get<BLAIInsights>(`${this.api}/${id}/ia/insights`);
  }
  gerarInsights(id: string): Observable<BLAIInsights> {
    return this.http.post<BLAIInsights>(`${this.api}/${id}/ia/insights`, {});
  }
  pdf(id: string): Observable<BLDownload> {
    return this.download(`${this.api}/${id}/pdf`, `bill-of-lading-${id}.pdf`);
  }
  relatorioPdf(filtros?: BLFilters): Observable<BLDownload> {
    return this.download(`${this.api}/relatorio.pdf`, 'bills-of-lading-relatorio.pdf', this.params(filtros));
  }
  relatorioCsv(filtros?: BLFilters): Observable<BLDownload> {
    return this.download(`${this.api}/relatorio.csv`, 'bills-of-lading-relatorio.csv', this.params(filtros));
  }
}
