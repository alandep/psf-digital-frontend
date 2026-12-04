import { Observable } from 'rxjs';
import {
  Arquivo,
  ArquivoDownload,
  AuditoriaPagina,
  ContainerInput,
  DocumentacaoDetalhe,
  DocumentacaoInput,
  Embarque,
  EmbarqueFinanceiroAtualizacao,
  EmbarqueFinanceiroConvertido,
  EmbarqueIaAutomacao,
  EmbarqueInput,
  EmbarqueLista,
  EmbarqueListaFiltros,
  GerarDocumentosResultado,
  IaResumo,
  LogisticsDashboard,
  OcrResultado,
  OpcaoReferencia,
  ShipmentStatus,
  StatusOficial
} from '../../../types/embarque';

// Gateway do módulo logística/embarques. Espelha 1:1 os endpoints de
// /bff/logistica/embarques (docs/embarques-contract.md). Sem mock e sem fallback.
export interface ILogisticsService {
  // --- Lista, resumo, alertas e dashboard ---
  listarEmbarques(filtros?: EmbarqueListaFiltros): Observable<EmbarqueLista>;
  /** Atalho: itens da primeira página (até 100) para combos de outras telas. */
  getEmbarques(filtros?: EmbarqueListaFiltros): Observable<Embarque[]>;
  getDashboard(): Observable<LogisticsDashboard>;

  // --- Opções de combos (/opcoes/*) ---
  opcoesExportadores(): Observable<OpcaoReferencia[]>;
  opcoesImportadores(): Observable<OpcaoReferencia[]>;
  opcoesCommodities(): Observable<OpcaoReferencia[]>;
  opcoesPortos(): Observable<OpcaoReferencia[]>;
  opcoesNavios(): Observable<OpcaoReferencia[]>;
  opcoesTransportadoras(): Observable<OpcaoReferencia[]>;
  opcoesContratos(): Observable<OpcaoReferencia[]>;

  // --- CRUD ---
  getEmbarqueById(id: string): Observable<Embarque>;
  createEmbarque(input: EmbarqueInput): Observable<Embarque>;
  updateEmbarque(id: string, input: EmbarqueInput): Observable<Embarque>;
  deleteEmbarque(id: string): Observable<void>;

  // --- Containers e transições ---
  adicionarContainer(id: string, input: ContainerInput): Observable<Embarque>;
  removerContainer(id: string, containerId: string): Observable<Embarque>;
  transicionar(id: string, destino: ShipmentStatus): Observable<Embarque>;

  // --- Financeiro ---
  getFinanceiro(id: string, data?: string): Observable<EmbarqueFinanceiroConvertido>;
  atualizarFinanceiro(id: string, input: EmbarqueFinanceiroAtualizacao): Observable<EmbarqueFinanceiroConvertido>;

  // --- Documentação ---
  getDocumentacao(id: string): Observable<DocumentacaoDetalhe>;
  vincularDocumentacao(id: string, input: DocumentacaoInput): Observable<DocumentacaoDetalhe>;
  gerarDocumentos(id: string): Observable<GerarDocumentosResultado>;

  // --- Status regulatório (somente leitura) ---
  getStatusOficial(id: string): Observable<StatusOficial>;

  // --- Arquivos e OCR ---
  anexarArquivo(id: string, docKind: string, file: File): Observable<Arquivo>;
  listarArquivos(id: string): Observable<Arquivo[]>;
  downloadArquivo(id: string, arquivoId: string): Observable<ArquivoDownload>;
  executarOcr(id: string, arquivoId: string): Observable<OcrResultado>;
  aplicarOcr(id: string, arquivoId: string, campos: string[]): Observable<Embarque>;

  // --- IA & Automação ---
  getIa(id: string): Observable<EmbarqueIaAutomacao>;
  gerarResumoIa(id: string): Observable<IaResumo>;

  // --- Auditoria ---
  listarAuditoria(id: string, page?: number, size?: number): Observable<AuditoriaPagina>;
  exportarAuditoriaCsv(id: string): Observable<Blob>;

  // --- Relatórios (blob) ---
  exportarRelatorioCsv(filtros?: EmbarqueListaFiltros): Observable<Blob>;
  exportarRelatorioPdf(filtros?: EmbarqueListaFiltros): Observable<Blob>;
}
