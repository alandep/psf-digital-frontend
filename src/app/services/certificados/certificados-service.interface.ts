import { Observable } from 'rxjs';
import {
  CertificadoAIInsights, CertificadoDocumento, CertificadoDownload, CertificadoExportacao, CertificadoFilters,
  CertificadoMetrics, CertificadoOptions, CertificadoRelatedDocRequest, CertificadoRequirement,
  CertificadoStatusChangeRequest, CertificadoTimelineEvent, CertificadoUploadResponse, CertificadoValidation,
  CertificadoWriteRequest
} from '../../../types/certificados-exportacao';

/** Contrato do BFF /bff/certificados (docs/certificados-contract.md). */
export interface ICertificadosService {
  listar(filtros?: CertificadoFilters): Observable<CertificadoExportacao[]>;
  metricas(): Observable<CertificadoMetrics>;
  opcoes(): Observable<CertificadoOptions>;
  criar(body: CertificadoWriteRequest): Observable<CertificadoExportacao>;
  obter(id: string): Observable<CertificadoExportacao>;
  atualizar(id: string, body: CertificadoWriteRequest): Observable<CertificadoExportacao>;
  validacoes(id: string): Observable<CertificadoValidation[]>;
  timeline(id: string): Observable<CertificadoTimelineEvent[]>;
  documentos(id: string): Observable<CertificadoDocumento[]>;
  exigencias(id: string): Observable<CertificadoRequirement[]>;
  validar(id: string): Observable<CertificadoExportacao>;
  mudarStatus(id: string, body: CertificadoStatusChangeRequest): Observable<CertificadoExportacao>;
  renovar(id: string): Observable<CertificadoExportacao>;
  enviarArquivo(id: string, file: File): Observable<CertificadoUploadResponse>;
  aplicarSugestoes(id: string, campos: string[]): Observable<CertificadoExportacao>;
  baixarArquivo(id: string): Observable<CertificadoDownload>;
  vincularDocumento(id: string, body: CertificadoRelatedDocRequest): Observable<CertificadoDocumento>;
  removerDocumento(id: string, docId: string): Observable<void>;
  insights(id: string): Observable<CertificadoAIInsights>;
  gerarInsights(id: string): Observable<CertificadoAIInsights>;
  pdf(id: string): Observable<CertificadoDownload>;
  relatorioPdf(filtros?: CertificadoFilters): Observable<CertificadoDownload>;
}
