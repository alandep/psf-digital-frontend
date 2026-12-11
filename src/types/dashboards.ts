// Contrato de Criar Dashboard / Meus Dashboards (docs/dashboards-contract.md).

export type TipoWidget = 'GRAFICO_LINHA' | 'GRAFICO_BARRA' | 'GRAFICO_PIZZA' | 'KPI' | 'TABELA' | 'MAPA';
export type GrupoMetrica = 'EXPORTACOES' | 'FINANCEIRO' | 'LOGISTICA' | 'RENTABILIDADE' | 'COMPLIANCE';

export interface MetricaCatalogo {
  metricCode: string;
  grupo: GrupoMetrica;
  rotulo: string;
  unidade: string;
  tiposCompativeis: TipoWidget[];
  parametros: string[];
  semFonteReal: boolean;
}

export interface WidgetParametros {
  periodoInicio?: string;
  periodoFim?: string;
  pais?: string;
  produtoId?: string;
  clienteId?: string;
}

export interface Widget {
  id?: string;
  tipo: TipoWidget;
  titulo: string;
  metricCode: string;
  posicao?: number;
  largura: 1 | 2 | 3;
  parametros: WidgetParametros;
}

export interface Dashboard {
  id: string;
  name: string;
  description?: string | null;
  colunas: 1 | 2 | 3;
  compartilhado: boolean;
  meu: boolean;
  donoNome?: string | null;
  widgets: Widget[];
  version: number;
  createdAt: string;
  updatedAt: string;
  permissao: 'LEITURA' | 'EDICAO';
  compartilhadoEm?: string | null;
  podeEditar: boolean;
}

export interface DashboardEntrada {
  nome: string;
  descricao?: string | null;
  colunas: 1 | 2 | 3;
  compartilhado: boolean;
  widgets: Omit<Widget, 'id' | 'posicao'>[];
  version?: number;
  permissao?: 'LEITURA' | 'EDICAO';
}

export interface WidgetDado {
  widgetId?: string | null;
  valor: number | null;
  variacaoPercentual: number | null;
  serie: { label: string; valor: number }[];
  semDados?: string | null;
}

export interface DashboardsKpis {
  totalDashboards: number;
  totalWidgets: number;
  compartilhados: number;
  ultimoUpdate: string | null;
}

export interface RascunhoDashboard {
  nome: string;
  descricao: string;
  colunas: 1 | 2 | 3;
  widgets: { tipo: TipoWidget; titulo: string; metricCode: string; largura: 1 | 2 | 3; parametros: WidgetParametros }[];
  origem: 'IA' | 'MODELO';
  avisos: string[];
}

export interface ExemploDashboard { id: string; titulo: string; descricao: string; prompt: string; rascunho: RascunhoDashboard; }

export const TIPO_WIDGET_LABEL: Record<TipoWidget, string> = {
  KPI: 'Indicador (KPI)', GRAFICO_LINHA: 'Gráfico de linha', GRAFICO_BARRA: 'Gráfico de barras',
  GRAFICO_PIZZA: 'Gráfico de pizza', TABELA: 'Tabela', MAPA: 'Mapa por país',
};
export const TIPO_WIDGET_ICONE: Record<TipoWidget, string> = {
  KPI: 'speed', GRAFICO_LINHA: 'show_chart', GRAFICO_BARRA: 'bar_chart', GRAFICO_PIZZA: 'pie_chart', TABELA: 'table_chart', MAPA: 'public',
};
export const GRUPO_LABEL: Record<GrupoMetrica, string> = {
  EXPORTACOES: 'Exportações', FINANCEIRO: 'Financeiro', LOGISTICA: 'Logística', RENTABILIDADE: 'Rentabilidade', COMPLIANCE: 'Compliance',
};

/** Formata o valor conforme a unidade do catálogo (pt-BR). */
export function formatarValor(v: number | null | undefined, unidade: string): string {
  if (v === null || v === undefined) return '—';
  switch (unidade) {
    case 'MOEDA': return v.toLocaleString('pt-BR', { style: 'currency', currency: 'USD', maximumFractionDigits: 0 });
    case 'MOEDA_POR_TONELADA': return `${v.toLocaleString('pt-BR', { style: 'currency', currency: 'USD', maximumFractionDigits: 2 })}/t`;
    case 'TAXA_CAMBIO': return v.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL', minimumFractionDigits: 4 });
    case 'PERCENTUAL': return `${v.toLocaleString('pt-BR', { maximumFractionDigits: 2 })}%`;
    case 'DIAS': return `${v.toLocaleString('pt-BR', { maximumFractionDigits: 1 })} dias`;
    default: return v.toLocaleString('pt-BR', { maximumFractionDigits: 2 });
  }
}
