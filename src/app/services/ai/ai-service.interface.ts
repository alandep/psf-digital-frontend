import { Observable } from 'rxjs';
import {
  AiAnalyzeRequest,
  AiAnalysisResult,
  AiReconcileRequest,
  AiReconciliationResult,
  AiJobView,
  AiUsageView,
  AiModelRouteView,
  NcmClassifyRequest,
  NcmClassificationResult,
  NlCreateRequest,
  ExportDraft,
  OcrRequest,
  OcrExtractionResult
} from '../../../types/ai-hub';

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export interface IAiService {
  analisar(req: AiAnalyzeRequest): Observable<AiAnalysisResult>;
  reconciliar(req: AiReconcileRequest): Observable<AiReconciliationResult>;
  analisarAsync(req: AiAnalyzeRequest): Observable<AiJobView>;
  jobStatus(id: string): Observable<AiJobView>;
  uso(): Observable<AiUsageView[]>;
  router(): Observable<AiModelRouteView[]>;
  classificarNcm(req: NcmClassifyRequest): Observable<NcmClassificationResult>;
  criarPorLinguagemNatural(req: NlCreateRequest): Observable<ExportDraft>;
  ocr(req: OcrRequest): Observable<OcrExtractionResult>;
  // OCR multimodal via upload direto (multipart). O backend armazena o binário
  // e executa o agente OCR da GCP; evita PUT cross-origin do navegador.
  ocrUpload(file: File, docKind: string): Observable<OcrExtractionResult>;
}
