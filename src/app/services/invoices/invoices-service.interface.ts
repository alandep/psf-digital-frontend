import { Observable } from 'rxjs';
import {
  Invoice, InvoiceAIInsights, InvoiceDownload, InvoiceFilters, InvoiceMetrics, InvoiceOptions, InvoiceProduct,
  InvoiceRelatedDoc, InvoiceRelatedDocRequest, InvoiceStatusChangeRequest, InvoiceTimelineEvent,
  InvoiceUploadResponse, InvoiceValidation, InvoiceWriteRequest
} from '../../../types/invoice';

export interface IInvoicesService {
  listar(filtros?: InvoiceFilters): Observable<Invoice[]>;
  metricas(): Observable<InvoiceMetrics>;
  opcoes(): Observable<InvoiceOptions>;
  criar(): Observable<Invoice>;
  criarDaExportacao(exportId: string): Observable<Invoice>;
  obter(id: string): Observable<Invoice>;
  atualizar(id: string, body: InvoiceWriteRequest): Observable<Invoice>;
  itens(id: string): Observable<InvoiceProduct[]>;
  salvarItens(id: string, itens: InvoiceProduct[]): Observable<InvoiceProduct[]>;
  duplicar(id: string): Observable<Invoice>;
  validacoes(id: string): Observable<InvoiceValidation[]>;
  timeline(id: string): Observable<InvoiceTimelineEvent[]>;
  documentos(id: string): Observable<InvoiceRelatedDoc[]>;
  validar(id: string): Observable<Invoice>;
  mudarStatus(id: string, body: InvoiceStatusChangeRequest): Observable<Invoice>;
  vincularDocumento(id: string, body: InvoiceRelatedDocRequest): Observable<InvoiceRelatedDoc>;
  removerDocumento(id: string, docId: string): Observable<void>;
  enviarArquivo(id: string, file: File): Observable<InvoiceUploadResponse>;
  aplicarSugestoes(id: string, campos: string[]): Observable<Invoice>;
  baixarArquivo(id: string): Observable<InvoiceDownload>;
  insights(id: string): Observable<InvoiceAIInsights>;
  gerarInsights(id: string): Observable<InvoiceAIInsights>;
  pdf(id: string): Observable<InvoiceDownload>;
  docx(id: string): Observable<InvoiceDownload>;
  relatorioPdf(filtros?: InvoiceFilters): Observable<InvoiceDownload>;
  relatorioDocx(filtros?: InvoiceFilters): Observable<InvoiceDownload>;
}
