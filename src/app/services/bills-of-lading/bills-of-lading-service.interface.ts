import { Observable } from 'rxjs';
import {
  BillOfLading, BLAIInsights, BLDocument, BLDownload, BLFilters, BLMetrics, BLOptions, BLStatusChangeRequest,
  BLTimelineEvent, BLUploadResponse, BLValidation, BLWriteRequest
} from '../../../types/bill-of-lading';

/** Contrato do BFF /bff/bills-of-lading (docs/bill-of-lading-contract.md). */
export interface IBillsOfLadingService {
  listar(filtros?: BLFilters): Observable<BillOfLading[]>;
  metricas(): Observable<BLMetrics>;
  opcoes(): Observable<BLOptions>;
  criar(): Observable<BillOfLading>;
  criarDaInvoice(invoiceId: string): Observable<BillOfLading>;
  obter(id: string): Observable<BillOfLading>;
  atualizar(id: string, body: BLWriteRequest): Observable<BillOfLading>;
  validacoes(id: string): Observable<BLValidation[]>;
  timeline(id: string): Observable<BLTimelineEvent[]>;
  documentos(id: string): Observable<BLDocument[]>;
  validar(id: string): Observable<BillOfLading>;
  mudarStatus(id: string, body: BLStatusChangeRequest): Observable<BillOfLading>;
  enviarArquivo(id: string, file: File): Observable<BLUploadResponse>;
  aplicarSugestoes(id: string, campos: string[]): Observable<BillOfLading>;
  baixarArquivo(id: string): Observable<BLDownload>;
  insights(id: string): Observable<BLAIInsights>;
  gerarInsights(id: string): Observable<BLAIInsights>;
  pdf(id: string): Observable<BLDownload>;
  relatorioPdf(filtros?: BLFilters): Observable<BLDownload>;
  relatorioCsv(filtros?: BLFilters): Observable<BLDownload>;
}
