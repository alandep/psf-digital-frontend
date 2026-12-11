// Catálogo de telas governadas por perfis de acesso. Espelha
// backend/src/main/java/com/eip/platform/security/CatalogoTelas.java (mesmos ids e ações):
// ao incluir uma tela aqui, inclua também no backend.
import { ModuleCatalog, PermissionAction, ScreenFeature } from '../types/perfil-acesso';

const CRUD: PermissionAction[] = ['view', 'create', 'edit', 'delete', 'export'];
const REP: PermissionAction[] = ['view', 'export'];
const VIEW: PermissionAction[] = ['view'];

function s(screenName: string, route: string, icon: string, actions: PermissionAction[]): ScreenFeature {
  return { screenId: route.replace(/\//g, '_'), screenName, route, icon, actions: [...actions] };
}

export const CATALOGO_TELAS: ModuleCatalog[] = [
  { moduleId: 'dashboards', moduleName: 'Dashboards', icon: 'dashboard', screens: [
    s('Dashboard Principal', 'dashboards/principal', 'dashboard', REP),
    s('Criar Dashboard', 'dashboards/criar', 'add_box', CRUD),
    s('Meus Dashboards', 'dashboards/meus', 'view_quilt', CRUD),
    s('Compartilhados', 'dashboards/compartilhados', 'share', REP)] },
  { moduleId: 'exportacoes', moduleName: 'Exportações', icon: 'inventory_2', screens: [
    s('Gerenciar Exportações', 'exportacoes/gerenciar', 'inventory_2', CRUD),
    s('Novos Pedidos', 'exportacoes/pedidos', 'add_shopping_cart', CRUD),
    s('Acompanhar Status', 'exportacoes/status', 'track_changes', REP)] },
  { moduleId: 'contratos', moduleName: 'Contratos', icon: 'assignment_turned_in', screens: [
    s('Contratos Ativos', 'contratos/ativos', 'assignment_turned_in', CRUD),
    s('Novos Contratos', 'contratos/novo', 'note_add', CRUD),
    s('Templates', 'contratos/templates', 'content_copy', CRUD)] },
  { moduleId: 'produtos', moduleName: 'Produtos', icon: 'category', screens: [
    s('Catálogo', 'produtos/catalogo', 'category', CRUD),
    s('Classificação NCM', 'produtos/ncm', 'label', CRUD),
    s('Certificações', 'produtos/certificacoes', 'verified', CRUD)] },
  { moduleId: 'lotes', moduleName: 'Lotes', icon: 'qr_code', screens: [
    s('Controle de Lotes', 'lotes/controle', 'qr_code', CRUD),
    s('Rastreabilidade', 'lotes/rastreabilidade', 'timeline', REP)] },
  { moduleId: 'documentos', moduleName: 'Documentos', icon: 'description', screens: [
    s('DU-E', 'documentos/due', 'description', CRUD),
    s('RE', 'documentos/re', 'receipt_long', CRUD),
    s('Certificados', 'documentos/certificados', 'verified', CRUD),
    s('Invoice', 'documentos/invoice', 'receipt', CRUD),
    s('Packing List', 'documentos/packing-list', 'list_alt', CRUD),
    s('Bill of Lading', 'documentos/bill-of-lading', 'sailing', CRUD)] },
  { moduleId: 'logistica', moduleName: 'Logística', icon: 'local_shipping', screens: [
    s('Embarques', 'logistica/embarque', 'departure_board', CRUD),
    s('Portos', 'logistica/portos', 'anchor', CRUD),
    s('Transportadoras', 'logistica/transportadoras', 'local_shipping', CRUD),
    s('Navios', 'logistica/navios', 'directions_boat', CRUD),
    s('Containers', 'logistica/containers', 'view_in_ar', CRUD)] },
  { moduleId: 'financeiro', moduleName: 'Financeiro', icon: 'account_balance', screens: [
    s('Contas a Receber', 'financeiro/contas-receber', 'trending_up', CRUD),
    s('Câmbio', 'financeiro/cambio', 'currency_exchange', CRUD),
    s('Pagamentos', 'financeiro/pagamentos', 'payment', CRUD),
    s('Trade Finance', 'financeiro/trade-finance', 'account_balance', CRUD),
    s('Hedge Cambial', 'financeiro/hedge', 'swap_horiz', CRUD)] },
  { moduleId: 'compliance', moduleName: 'Compliance', icon: 'gavel', screens: [
    s('Licenças', 'compliance/licencas', 'assignment', CRUD),
    s('Regulamentações', 'compliance/regulamentacoes', 'policy', CRUD),
    s('Due Diligence', 'compliance/due-diligence', 'policy', CRUD),
    s('Sanções', 'compliance/sancoes', 'shield', CRUD)] },
  { moduleId: 'rentabilidade', moduleName: 'Rentabilidade', icon: 'insights', screens: [
    s('Análise', 'rentabilidade/analise', 'trending_up', REP),
    s('Simulador', 'rentabilidade/simulador', 'calculate', REP),
    s('Cenários', 'rentabilidade/cenarios', 'insights', CRUD)] },
  { moduleId: 'integracoes', moduleName: 'Integrações Governamentais', icon: 'cloud_sync', screens: [
    s('Siscomex', 'integracoes/siscomex', 'cloud_sync', CRUD),
    s('MAPA', 'integracoes/mapa', 'agriculture', CRUD),
    s('Status Serviços', 'integracoes/status', 'cloud_done', REP)] },
  { moduleId: 'automacao', moduleName: 'Automação e Regras', icon: 'rule', screens: [
    s('Criar Regra', 'automacao/criar-regra', 'rule', CRUD),
    s('Regras Ativas', 'automacao/regras-ativas', 'rule_folder', CRUD),
    s('Histórico', 'automacao/historico', 'history', REP)] },
  { moduleId: 'construtor', moduleName: 'Construtor de Telas', icon: 'dashboard_customize', screens: [
    s('Nova Tela', 'construtor/nova-tela', 'add_box', CRUD),
    s('Minhas Telas', 'construtor/minhas-telas', 'web', CRUD),
    s('Templates', 'construtor/templates', 'dashboard_customize', CRUD)] },
  { moduleId: 'clientes', moduleName: 'Clientes/CRM', icon: 'account_circle', screens: [
    s('Visão 360', 'clientes/visao-360', 'account_circle', CRUD),
    s('Contatos', 'clientes/contatos', 'contacts', CRUD),
    s('Oportunidades', 'clientes/oportunidades', 'trending_up', CRUD)] },
  { moduleId: 'supply-chain', moduleName: 'Supply Chain', icon: 'factory', screens: [
    s('Fornecedores', 'supply-chain/fornecedores', 'factory', CRUD)] },
  { moduleId: 'esg', moduleName: 'ESG/Sustentabilidade', icon: 'nature', screens: [
    s('Sustentabilidade', 'esg/sustentabilidade', 'nature', REP)] },
  { moduleId: 'ai-operations', moduleName: 'AI Operations', icon: 'monitoring', screens: [
    s('Dashboard IA', 'ai-operations/dashboard', 'monitoring', REP)] },
  { moduleId: 'command-center', moduleName: 'Command Center', icon: 'hub', screens: [
    s('Command Center', 'command-center', 'hub', VIEW)] },
  { moduleId: 'marketplace', moduleName: 'Marketplace', icon: 'storefront', screens: [
    s('Marketplace', 'marketplace', 'storefront', VIEW)] },
  { moduleId: 'analytics', moduleName: 'Analytics', icon: 'query_stats', screens: [
    s('Data Explorer', 'analytics/data-explorer', 'query_stats', REP)] },
  { moduleId: 'relatorios', moduleName: 'Relatórios', icon: 'summarize', screens: [
    s('Exportações', 'relatorios/exportacoes', 'flight_takeoff', REP),
    s('Rentabilidade', 'relatorios/rentabilidade', 'trending_up', REP),
    s('Compliance', 'relatorios/compliance', 'gavel', REP),
    s('Logística', 'relatorios/logistica', 'local_shipping', REP)] },
  { moduleId: 'admin', moduleName: 'Administração', icon: 'admin_panel_settings', screens: [
    s('Usuários', 'admin/usuarios', 'group', CRUD),
    s('Empresas', 'admin/empresas', 'business', CRUD),
    s('Configurações', 'admin/configuracoes', 'tune', CRUD),
    s('Auditoria', 'admin/auditoria', 'history', REP),
    s('Perfis de Acesso', 'admin/perfis-acesso', 'admin_panel_settings', CRUD)] }
];

/** Aliases de ids usados pelo backend que correspondem a telas do catálogo. */
const ALIASES: Record<string, string> = {
  'ai-operations/painel': 'ai-operations/dashboard',
  'ai-operations/router': 'ai-operations/dashboard',
  'crm/clientes': 'clientes/visao-360',
  'crm/leads': 'clientes/oportunidades',
  'crm/oportunidades': 'clientes/oportunidades',
  orders: 'exportacoes/pedidos'
};

const ROTAS = new Set(CATALOGO_TELAS.flatMap((m) => m.screens.map((sc) => sc.route)));

/** Normaliza um screenId ('_' ou '/') para a rota do catálogo. */
export function normalizarTela(screenId: string): string {
  const r = (screenId || '').trim().replace(/_/g, '/').replace(/^\/+|\/+$/g, '').toLowerCase();
  return ALIASES[r] ?? r;
}

export function telaGovernada(screenId: string): boolean {
  return ROTAS.has(normalizarTela(screenId));
}
