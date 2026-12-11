import { Observable } from 'rxjs';
import {
  Exportacao,
  ExportacaoFilterOptions,
  ExportacaoDashboard,
  AIAssistantMessage
} from '../../../types/exportacao';
import { ResultadoPreenchimentoIa } from '../../shared/components/preencher-com-ia/preencher-com-ia.component';

/** Pendência calculada pelo backend (documentos, certificados obrigatórios, prazos). */
export interface PendenciaExportacao {
  codigo: string;
  tipo: 'compliance' | 'logistics' | 'documentation' | 'financial' | 'deadline';
  severidade: 'low' | 'medium' | 'high' | 'critical';
  erro: boolean;
  mensagem: string;
}

/** GET /bff/exportacoes/{id}/validacao */
export interface ValidacaoExportacao {
  valid: boolean;
  errors: string[];
  warnings: string[];
  completude: number;
  risco: number;
  pendencias: PendenciaExportacao[];
}

/** Item de documento consolidado (Commercial Invoice, Packing List, DU-E, BL, certificados exigidos). */
export interface DocumentoResumo {
  document_type: string;
  document_name: string;
  status: 'Approved' | 'Pending';
  detail: string;
}

/** Exportação com os dados consolidados do backend (lista e detalhe). */
export type ExportacaoCompleta = Exportacao & {
  status_backend?: string;
  origem?: 'MANUAL' | 'IA' | 'OCR';
  due_status?: string | null;
  embarque_status?: string | null;
  vessel_name?: string | null;
  booking_number?: string | null;
  pendencias?: PendenciaExportacao[];
  documentos?: DocumentoResumo[];
};

/** Último teste de conexão do Siscomex do Tenant (somente leitura). */
export interface SiscomexSaude {
  status: string;
  rotulo: string;
  ok: boolean;
  testadoEm: string | null;
  latenciaMs: number | null;
}

export type PainelExportacoes = Omit<ExportacaoDashboard, 'complianceScore' | 'siscomexIntegrationHealth' | 'averageProcessingTime'> & {
  complianceScore: number | null;
  dueRegistradaRate: number | null;
  averageProcessingTime: number | null;
  exportacoesAtivas: number;
  valoresPorMoeda: Record<string, number>;
  totalAlertas: number;
  siscomex: SiscomexSaude | null;
};

/** Corpo de gravação completa do stepper (agregado + campos de tela). */
export interface SalvarExportacaoPayload {
  customerId: string | null;
  destinationCountry: string;
  incoterm: string;
  currency: string;
  totalCost: number | null;
  itens: { productId: string; description: string; quantity: number; unitPrice: number }[];
  detalhes: Record<string, unknown>;
  origem: 'MANUAL' | 'IA' | 'OCR';
}

export interface IExportacaoService {
  getExportacoes(filters?: ExportacaoFilterOptions): Observable<ExportacaoCompleta[]>;
  getExportacaoById(id: string): Observable<ExportacaoCompleta | null>;
  createExportacao(exportacao: Partial<Exportacao>): Observable<Exportacao>;
  updateExportacao(id: string, exportacao: Partial<Exportacao>): Observable<Exportacao>;
  deleteExportacao(id: string): Observable<boolean>;
  // Embarque: idempotente no backend (no-op quando já embarcada).
  marcarEmbarcado(id: string): Observable<Exportacao>;
  // RASCUNHO → CONFIRMADA; optimistic locking (409 em conflito).
  confirmarExportacao(id: string): Observable<Exportacao>;
  getDashboardData(): Observable<PainelExportacoes>;
  salvarCompleta(id: string | null, payload: SalvarExportacaoPayload): Observable<{ export_id: string; export_number: string }>;
  validateExportacao(exportId: string): Observable<ValidacaoExportacao>;
  /** Assistente: Gemini com os dados reais do Tenant (fallback por regras). */
  processAIQuery(query: string, contextExportId?: string): Observable<AIAssistantMessage[]>;
  preencherPorTexto(texto: string): Observable<ResultadoPreenchimentoIa>;
  preencherPorDocumento(file: File): Observable<ResultadoPreenchimentoIa>;
}
