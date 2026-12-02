import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams, HttpResponse } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { environment } from '../../../environments/environment';
import { filenameFromDisposition } from '../due/due-http.service';
import { IInvoicesService } from './invoices-service.interface';
import {
  Invoice, InvoiceAIInsights, InvoiceDownload, InvoiceFilters, InvoiceMetrics, InvoiceOptions, InvoiceProduct,
  InvoiceRelatedDoc, InvoiceRelatedDocRequest, InvoiceStatusChangeRequest, InvoiceTimelineEvent,
  InvoiceUploadResponse, InvoiceValidation, InvoiceWriteRequest
} from '../../../types/invoice';

/** Cliente do BFF /bff/invoices (contrato docs/invoice-contract.md). */
@Injectable({ providedIn: 'root' })
export class InvoicesHttpService implements IInvoicesService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/invoices`;

  private params(f?: InvoiceFilters): HttpParams {
    let p = new HttpParams();
    if (!f) return p;
    for (const [k, v] of Object.entries(f)) {
      if (v !== null && v !== undefined && String(v).trim() !== '') p = p.set(k, String(v).trim());
    }
    return p;
  }

  private download(url: string, fallback: string, params?: HttpParams): Observable<InvoiceDownload> {
    return this.http.get(url, { params, observe: 'response', responseType: 'blob' }).pipe(
      map((r: HttpResponse<Blob>) => ({
        blob: r.body as Blob,
        filename: filenameFromDisposition(r.headers.get('Content-Disposition'), fallback)
      }))
    );
  }

  listar(filtros?: InvoiceFilters): Observable<Invoice[]> {
    return this.http.get<Invoice[]>(this.api, { params: this.params(filtros) });
  }
  metricas(): Observable<InvoiceMetrics> { return this.http.get<InvoiceMetrics>(`${this.api}/metricas`); }
  opcoes(): Observable<InvoiceOptions> { return this.http.get<InvoiceOptions>(`${this.api}/opcoes`); }
  criar(): Observable<Invoice> { return this.http.post<Invoice>(this.api, {}); }
  criarDaExportacao(exportId: string): Observable<Invoice> {
    return this.http.post<Invoice>(`${this.api}/da-exportacao/${exportId}`, {});
  }
  obter(id: string): Observable<Invoice> { return this.http.get<Invoice>(`${this.api}/${id}`); }
  atualizar(id: string, body: InvoiceWriteRequest): Observable<Invoice> {
    return this.http.put<Invoice>(`${this.api}/${id}`, body);
  }
  itens(id: string): Observable<InvoiceProduct[]> {
    return this.http.get<InvoiceProduct[]>(`${this.api}/${id}/itens`);
  }
  salvarItens(id: string, itens: InvoiceProduct[]): Observable<InvoiceProduct[]> {
    return this.http.put<InvoiceProduct[]>(`${this.api}/${id}/itens`, itens);
  }
  duplicar(id: string): Observable<Invoice> { return this.http.post<Invoice>(`${this.api}/${id}/duplicar`, {}); }
  validacoes(id: string): Observable<InvoiceValidation[]> {
    return this.http.get<InvoiceValidation[]>(`${this.api}/${id}/validacoes`);
  }
  timeline(id: string): Observable<InvoiceTimelineEvent[]> {
    return this.http.get<InvoiceTimelineEvent[]>(`${this.api}/${id}/timeline`);
  }
  documentos(id: string): Observable<InvoiceRelatedDoc[]> {
    return this.http.get<InvoiceRelatedDoc[]>(`${this.api}/${id}/documentos`);
  }
  validar(id: string): Observable<Invoice> { return this.http.post<Invoice>(`${this.api}/${id}/validar`, {}); }
  mudarStatus(id: string, body: InvoiceStatusChangeRequest): Observable<Invoice> {
    return this.http.post<Invoice>(`${this.api}/${id}/status`, body);
  }
  vincularDocumento(id: string, body: InvoiceRelatedDocRequest): Observable<InvoiceRelatedDoc> {
    return this.http.post<InvoiceRelatedDoc>(`${this.api}/${id}/documentos`, body);
  }
  removerDocumento(id: string, docId: string): Observable<void> {
    return this.http.delete<void>(`${this.api}/${id}/documentos/${docId}`);
  }
  enviarArquivo(id: string, file: File): Observable<InvoiceUploadResponse> {
    const form = new FormData();
    form.append('file', file, file.name);
    return this.http.post<InvoiceUploadResponse>(`${this.api}/${id}/arquivo`, form);
  }
  aplicarSugestoes(id: string, campos: string[]): Observable<Invoice> {
    return this.http.post<Invoice>(`${this.api}/${id}/aplicar-sugestoes`, { campos });
  }
  baixarArquivo(id: string): Observable<InvoiceDownload> {
    return this.download(`${this.api}/${id}/arquivo/download`, `invoice-${id}`);
  }
  insights(id: string): Observable<InvoiceAIInsights> {
    return this.http.get<InvoiceAIInsights>(`${this.api}/${id}/ia/insights`);
  }
  gerarInsights(id: string): Observable<InvoiceAIInsights> {
    return this.http.post<InvoiceAIInsights>(`${this.api}/${id}/ia/insights`, {});
  }
  pdf(id: string): Observable<InvoiceDownload> { return this.download(`${this.api}/${id}/pdf`, `invoice-${id}.pdf`); }
  docx(id: string): Observable<InvoiceDownload> { return this.download(`${this.api}/${id}/docx`, `invoice-${id}.docx`); }
  relatorioPdf(filtros?: InvoiceFilters): Observable<InvoiceDownload> {
    return this.download(`${this.api}/relatorio.pdf`, 'invoices-relatorio.pdf', this.params(filtros));
  }
  relatorioDocx(filtros?: InvoiceFilters): Observable<InvoiceDownload> {
    return this.download(`${this.api}/relatorio.docx`, 'invoices-relatorio.docx', this.params(filtros));
  }
}
