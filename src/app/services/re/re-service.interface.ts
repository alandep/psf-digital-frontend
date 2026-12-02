import { Observable } from 'rxjs';
import {
  REConvertResult, REDivergence, REDocument, REDownload, REFilters, REImportResult, REMetrics, REOptions,
  REProduct, REAIInsights, RETimelineEvent, REWriteRequest, RegistroExportacao
} from '../../../types/registro-exportacao';

/** Contrato do BFF /bff/re (docs/re-contract.md). */
export interface IReService {
  listar(filtros?: REFilters): Observable<RegistroExportacao[]>;
  metricas(): Observable<REMetrics>;
  opcoes(): Observable<REOptions>;
  modeloCsv(): Observable<REDownload>;
  importar(file: File): Observable<REImportResult>;
  criar(body: REWriteRequest): Observable<RegistroExportacao>;
  obter(id: string): Observable<RegistroExportacao>;
  atualizar(id: string, body: REWriteRequest): Observable<RegistroExportacao>;
  itens(id: string): Observable<REProduct[]>;
  documentos(id: string): Observable<REDocument[]>;
  divergencias(id: string): Observable<REDivergence[]>;
  timeline(id: string): Observable<RETimelineEvent[]>;
  validar(id: string): Observable<RegistroExportacao>;
  converter(id: string): Observable<REConvertResult>;
  arquivar(id: string): Observable<RegistroExportacao>;
  insights(id: string): Observable<REAIInsights>;
  gerarInsights(id: string): Observable<REAIInsights>;
  pdf(id: string): Observable<REDownload>;
  relatorioPdf(filtros?: REFilters): Observable<REDownload>;
}
