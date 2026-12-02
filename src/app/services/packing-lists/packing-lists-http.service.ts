import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams, HttpResponse } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { environment } from '../../../environments/environment';
import { filenameFromDisposition } from '../due/due-http.service';
import { IPackingListsService } from './packing-lists-service.interface';
import {
  PackingList, PackingListAIInsights, PackingListDocument, PackingListDownload, PackingListFilters,
  PackingListItem, PackingListMetrics, PackingListOptions, PackingListStatusChangeRequest,
  PackingListTimelineEvent, PackingListUploadResponse, PackingListValidation, PackingListWriteRequest
} from '../../../types/packing-list';

/** Cliente do BFF /bff/packing-lists (contrato docs/packing-list-contract.md). */
@Injectable({ providedIn: 'root' })
export class PackingListsHttpService implements IPackingListsService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/packing-lists`;

  private params(f?: PackingListFilters): HttpParams {
    let p = new HttpParams();
    if (!f) return p;
    for (const [k, v] of Object.entries(f)) {
      if (v !== null && v !== undefined && String(v).trim() !== '') p = p.set(k, String(v).trim());
    }
    return p;
  }

  private download(url: string, fallback: string, params?: HttpParams): Observable<PackingListDownload> {
    return this.http.get(url, { params, observe: 'response', responseType: 'blob' }).pipe(
      map((r: HttpResponse<Blob>) => ({
        blob: r.body as Blob,
        filename: filenameFromDisposition(r.headers.get('Content-Disposition'), fallback)
      }))
    );
  }

  listar(filtros?: PackingListFilters): Observable<PackingList[]> {
    return this.http.get<PackingList[]>(this.api, { params: this.params(filtros) });
  }
  metricas(): Observable<PackingListMetrics> { return this.http.get<PackingListMetrics>(`${this.api}/metricas`); }
  opcoes(): Observable<PackingListOptions> { return this.http.get<PackingListOptions>(`${this.api}/opcoes`); }
  criar(): Observable<PackingList> { return this.http.post<PackingList>(this.api, {}); }
  criarDaInvoice(invoiceId: string): Observable<PackingList> {
    return this.http.post<PackingList>(`${this.api}/da-invoice/${invoiceId}`, {});
  }
  obter(id: string): Observable<PackingList> { return this.http.get<PackingList>(`${this.api}/${id}`); }
  atualizar(id: string, body: PackingListWriteRequest): Observable<PackingList> {
    return this.http.put<PackingList>(`${this.api}/${id}`, body);
  }
  itens(id: string): Observable<PackingListItem[]> {
    return this.http.get<PackingListItem[]>(`${this.api}/${id}/itens`);
  }
  salvarItens(id: string, itens: PackingListItem[]): Observable<PackingListItem[]> {
    return this.http.put<PackingListItem[]>(`${this.api}/${id}/itens`, itens);
  }
  validacoes(id: string): Observable<PackingListValidation[]> {
    return this.http.get<PackingListValidation[]>(`${this.api}/${id}/validacoes`);
  }
  timeline(id: string): Observable<PackingListTimelineEvent[]> {
    return this.http.get<PackingListTimelineEvent[]>(`${this.api}/${id}/timeline`);
  }
  documentos(id: string): Observable<PackingListDocument[]> {
    return this.http.get<PackingListDocument[]>(`${this.api}/${id}/documentos`);
  }
  validar(id: string): Observable<PackingList> { return this.http.post<PackingList>(`${this.api}/${id}/validar`, {}); }
  mudarStatus(id: string, body: PackingListStatusChangeRequest): Observable<PackingList> {
    return this.http.post<PackingList>(`${this.api}/${id}/status`, body);
  }
  enviarArquivo(id: string, file: File): Observable<PackingListUploadResponse> {
    const form = new FormData();
    form.append('file', file, file.name);
    return this.http.post<PackingListUploadResponse>(`${this.api}/${id}/arquivo`, form);
  }
  aplicarSugestoes(id: string, campos: string[]): Observable<PackingList> {
    return this.http.post<PackingList>(`${this.api}/${id}/aplicar-sugestoes`, { campos });
  }
  baixarArquivo(id: string): Observable<PackingListDownload> {
    return this.download(`${this.api}/${id}/arquivo/download`, `packing-list-${id}`);
  }
  insights(id: string): Observable<PackingListAIInsights> {
    return this.http.get<PackingListAIInsights>(`${this.api}/${id}/ia/insights`);
  }
  gerarInsights(id: string): Observable<PackingListAIInsights> {
    return this.http.post<PackingListAIInsights>(`${this.api}/${id}/ia/insights`, {});
  }
  pdf(id: string): Observable<PackingListDownload> {
    return this.download(`${this.api}/${id}/pdf`, `packing-list-${id}.pdf`);
  }
  relatorioPdf(filtros?: PackingListFilters): Observable<PackingListDownload> {
    return this.download(`${this.api}/relatorio.pdf`, 'packing-lists-relatorio.pdf', this.params(filtros));
  }
  relatorioCsv(filtros?: PackingListFilters): Observable<PackingListDownload> {
    return this.download(`${this.api}/relatorio.csv`, 'packing-lists-relatorio.csv', this.params(filtros));
  }
}
