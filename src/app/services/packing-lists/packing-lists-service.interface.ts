import { Observable } from 'rxjs';
import {
  PackingList, PackingListAIInsights, PackingListDocument, PackingListDownload, PackingListFilters,
  PackingListItem, PackingListMetrics, PackingListOptions, PackingListStatusChangeRequest,
  PackingListTimelineEvent, PackingListUploadResponse, PackingListValidation, PackingListWriteRequest
} from '../../../types/packing-list';

export interface IPackingListsService {
  listar(filtros?: PackingListFilters): Observable<PackingList[]>;
  metricas(): Observable<PackingListMetrics>;
  opcoes(): Observable<PackingListOptions>;
  criar(): Observable<PackingList>;
  criarDaInvoice(invoiceId: string): Observable<PackingList>;
  obter(id: string): Observable<PackingList>;
  atualizar(id: string, body: PackingListWriteRequest): Observable<PackingList>;
  itens(id: string): Observable<PackingListItem[]>;
  salvarItens(id: string, itens: PackingListItem[]): Observable<PackingListItem[]>;
  validacoes(id: string): Observable<PackingListValidation[]>;
  timeline(id: string): Observable<PackingListTimelineEvent[]>;
  documentos(id: string): Observable<PackingListDocument[]>;
  validar(id: string): Observable<PackingList>;
  mudarStatus(id: string, body: PackingListStatusChangeRequest): Observable<PackingList>;
  enviarArquivo(id: string, file: File): Observable<PackingListUploadResponse>;
  aplicarSugestoes(id: string, campos: string[]): Observable<PackingList>;
  baixarArquivo(id: string): Observable<PackingListDownload>;
  insights(id: string): Observable<PackingListAIInsights>;
  gerarInsights(id: string): Observable<PackingListAIInsights>;
  pdf(id: string): Observable<PackingListDownload>;
  relatorioPdf(filtros?: PackingListFilters): Observable<PackingListDownload>;
  relatorioCsv(filtros?: PackingListFilters): Observable<PackingListDownload>;
}
