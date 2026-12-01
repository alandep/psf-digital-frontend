import { Observable } from 'rxjs';
import {
  DUE, DueAIInsights, DueAttribute, DueAuditEntry, DueCreateRequest, DueDocument, DueDownload,
  DueFilters, DueMetrics, DueOptions, DueProduct, DueStatusChangeRequest, DueTimelineEvent,
  DueUpdateRequest, DueUploadResponse, DueValidation, DueDocType
} from '../../../types/due';

/** Contrato do BFF /bff/due (docs/due-contract.md). */
export interface IDueService {
  listar(filtros?: DueFilters): Observable<DUE[]>;
  metricas(): Observable<DueMetrics>;
  opcoes(): Observable<DueOptions>;
  criar(body?: DueCreateRequest): Observable<DUE>;
  criarDaExportacao(exportId: string): Observable<DUE>;
  obter(id: string): Observable<DUE>;
  atualizar(id: string, body: DueUpdateRequest): Observable<DUE>;
  itens(id: string): Observable<DueProduct[]>;
  salvarItens(id: string, itens: DueProduct[]): Observable<DueProduct[]>;
  atributos(id: string): Observable<DueAttribute[]>;
  salvarAtributos(id: string, atributos: DueAttribute[]): Observable<DueAttribute[]>;
  sugerirAtributosIa(id: string): Observable<DueAttribute[]>;
  documentos(id: string): Observable<DueDocument[]>;
  enviarDocumento(id: string, file: File, docType: DueDocType): Observable<DueUploadResponse>;
  aplicarSugestoes(id: string, campos: string[]): Observable<DUE>;
  downloadDocumento(id: string, docId: string): Observable<{ url: string }>;
  validacoes(id: string): Observable<DueValidation[]>;
  timeline(id: string): Observable<DueTimelineEvent[]>;
  auditoria(id: string): Observable<DueAuditEntry[]>;
  alterarStatus(id: string, body: DueStatusChangeRequest): Observable<DUE>;
  insights(id: string): Observable<DueAIInsights>;
  gerarInsights(id: string): Observable<DueAIInsights>;
  sincronizarSiscomex(id: string, numeroOficial?: string): Observable<DUE>;
  pdf(id: string): Observable<DueDownload>;
  xml(id: string): Observable<DueDownload>;
  relatorioPdf(filtros?: DueFilters): Observable<DueDownload>;
}
