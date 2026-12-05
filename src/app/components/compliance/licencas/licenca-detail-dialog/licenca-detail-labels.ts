import {
  LicencaStatus,
  LicencaTipo,
  PlanoAcaoPrioridade,
  PlanoAcaoStatus,
  RestricaoSeveridade,
  RestricaoTipo,
  Risco,
  VerificacaoStatus,
  VerificacaoTipo,
} from '../../../../../types/licencas';

export const TIPO_LABEL: Record<LicencaTipo, string> = {
  EXPORTACAO: 'Exportação',
  REGISTRO_ESPECIAL: 'Registro Especial',
  SANITARIA: 'Sanitária',
  FITOSSANITARIA: 'Fitossanitária',
  AMBIENTAL: 'Ambiental',
  PRODUTOS_CONTROLADOS: 'Produtos Controlados',
  OUTRAS: 'Outras',
};

export const STATUS_LABEL: Record<LicencaStatus, string> = {
  ATIVA: 'Ativa',
  PENDENTE: 'Pendente',
  EM_RENOVACAO: 'Em Renovação',
  SUSPENSA: 'Suspensa',
  VENCIDA: 'Vencida',
  CANCELADA: 'Cancelada',
};

export const RISCO_LABEL: Record<Risco, string> = {
  MUITO_BAIXO: 'Muito Baixo',
  BAIXO: 'Baixo',
  MEDIO: 'Médio',
  ALTO: 'Alto',
  CRITICO: 'Crítico',
};

export const VERIFICACAO_TIPO_LABEL: Record<VerificacaoTipo, string> = {
  DOCUMENTACAO: 'Documentação completa',
  VALIDADE: 'Validade',
  DADOS_OBRIGATORIOS: 'Dados obrigatórios',
  EXIGENCIAS_PAIS: 'Exigências do país',
  RESTRICOES: 'Restrições',
  STATUS_OFICIAL: 'Status oficial',
};

export const VERIFICACAO_STATUS_LABEL: Record<VerificacaoStatus, string> = {
  CONFORME: 'Conforme',
  NAO_CONFORME: 'Não conforme',
  PENDENTE: 'Pendente',
  EM_ANALISE: 'Em análise',
};

export const RESTRICAO_TIPO_LABEL: Record<RestricaoTipo, string> = {
  EMBARGO: 'Embargo',
  PROIBICAO: 'Proibição',
  RESTRICAO_SANITARIA: 'Restrição sanitária',
  RESTRICAO_FITOSSANITARIA: 'Restrição fitossanitária',
  SANCAO: 'Sanção',
  OUTRA: 'Outra',
};

export const SEVERIDADE_LABEL: Record<RestricaoSeveridade, string> = {
  BAIXA: 'Baixa',
  MEDIA: 'Média',
  ALTA: 'Alta',
  CRITICA: 'Crítica',
};

export const PRIORIDADE_LABEL: Record<PlanoAcaoPrioridade, string> = {
  BAIXA: 'Baixa',
  MEDIA: 'Média',
  ALTA: 'Alta',
  CRITICA: 'Crítica',
};

export const PLANO_STATUS_LABEL: Record<PlanoAcaoStatus, string> = {
  ABERTO: 'Aberto',
  EM_ANDAMENTO: 'Em andamento',
  CONCLUIDO: 'Concluído',
  CANCELADO: 'Cancelado',
};

export const OCR_STATUS_LABEL: Record<string, string> = {
  NAO_EXECUTADO: 'OCR não executado',
  CONCLUIDO: 'OCR concluído',
  FALHA: 'Falha no OCR',
  SEM_FRANQUIA: 'Franquia de IA esgotada',
};

export const CAMPO_SUGESTAO_LABEL: Record<string, string> = {
  officialNumber: 'Nº oficial',
  regulatoryBodyId: 'Órgão regulador',
  productId: 'Produto',
  destinationCountryCode: 'País de destino',
  issueDate: 'Data de emissão',
  expiryDate: 'Data de validade',
};

export const TIPOS_ANEXO_PERMITIDOS = ['application/pdf', 'image/png', 'image/jpeg'];
export const TAMANHO_MAXIMO_ANEXO = 15 * 1024 * 1024;

/** Mensagem de erro de um arquivo a anexar (PDF/PNG/JPEG até 15 MB) ou null se válido. */
export function erroArquivoAnexo(file: File): string | null {
  if (!TIPOS_ANEXO_PERMITIDOS.includes(file.type)) return 'Formato não permitido. Envie PDF, PNG ou JPEG.';
  if (file.size > TAMANHO_MAXIMO_ANEXO) return 'Arquivo maior que 15 MB.';
  if (file.size === 0) return 'Arquivo vazio.';
  return null;
}

export const LABELS_FALLBACK = (map: Record<string, string>, k: string | undefined): string =>
  k ? (map[k] ?? k) : 'Sem dados';
