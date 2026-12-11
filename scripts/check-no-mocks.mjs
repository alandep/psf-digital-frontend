#!/usr/bin/env node
// Verificação automática de mocks (Requisito 1.8 da spec de Embarques/Portos/Transportadoras e
// Requisito 20.7 da spec de Navios/Containers/Licenças).
// Falha (exit 1) se Math.random, console.log, "Mock" ou importação de *MockService
// forem encontrados nos arquivos das telas Embarques, Portos, Transportadoras, Navios, Containers
// e Compliance & Licenças (incluindo seus diálogos), e (Requisito 19.9 da spec
// compliance-dashboards-producao) nas telas Regulamentações, Due Diligence, Sanções,
// Criar Dashboard, Meus Dashboards e Construtor de Telas.
import { readdirSync, readFileSync, statSync, existsSync } from 'node:fs';
import { join, relative, resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const components = join(root, 'src', 'app', 'components');
const logistica = join(components, 'logistica');

// Diretórios das telas (embarque*, portos*, transportadoras* incl. transportadora-detail-dialog,
// navios* e containers* incl. os diálogos de detalhe) e Compliance & Licenças (licencas*).
const targets = [
  ...['embarque', 'portos', 'transportadoras', 'navios', 'containers'].map((d) => join(logistica, d)),
  join(components, 'compliance', 'licencas'),
  // Diálogos de cadastro de Navios e Containers (Novo Navio / Novo Container).
  join(logistica, 'dialogs', 'novo-navio-dialog.component.ts'),
  join(logistica, 'dialogs', 'novo-container-dialog.component.ts'),
  // Spec compliance-dashboards-producao (Requisito 19.9): Regulamentações, Due Diligence, Sanções,
  // Criar Dashboard, Meus Dashboards e Construtor de Telas. Enquanto as telas não migram (tarefas 3.25, 5.20, 7.26 e
  // 9.x), esta verificação aponta os mocks remanescentes e termina com exit 1.
  join(components, 'compliance', 'regulamentacoes'),
  join(components, 'compliance', 'due-diligence'),
  join(components, 'compliance', 'sancoes'),
  // Diálogos: nova-screening-dialog, resolucao-dialog e regulamentacao-detail-dialog.
  join(components, 'compliance', 'dialogs'),
  join(components, 'dashboards', 'dashboards-criar'),
  join(components, 'dashboards', 'meus-dashboards'),
  join(components, 'construtor'),
  // Rodada 3: Dashboards Compartilhados, Automação (Criar Regra, Regras Ativas, Histórico) e Clientes Visão 360.
  join(components, 'dashboards', 'compartilhados'),
  join(components, 'automacao'),
  join(components, 'crm', 'visao-360'),
  join(components, 'crm', 'dialogs', 'novo-cliente-dialog.component.ts'),
  // Rodada 4: Contatos, Oportunidades, Fornecedores, ESG & Sustentabilidade e Command Center.
  join(components, 'crm'),
  join(components, 'supply-chain'),
  join(components, 'esg'),
  join(components, 'command-center'),
  // Rodada 5: Notificações, Marketplace, Central de Conhecimento, Data Explorer e Relatório de Exportações.
  join(components, 'notificacoes'),
  join(components, 'marketplace'),
  join(components, 'conhecimento'),
  join(components, 'analytics', 'data-explorer'),
  join(components, 'relatorios'),
  // Rodada 6: Relatórios de Rentabilidade, Compliance e Logístico, Configurações do Sistema e Trilha de Auditoria.
  join(components, 'admin', 'configuracoes'),
  join(components, 'admin', 'auditoria'),
  // Rodada 7: Perfis de Acesso, Usuários da Equipe, SaaS Command Center, Eventos de Produto, CMS Intelligence, Publicidade, Leads, Conversão por Canal, Institucional e Meu Perfil.
  join(components, 'admin', 'perfis-acesso'),
  join(components, 'admin', 'equipe'),
  join(components, 'super-admin', 'saas-command-center'),
  join(components, 'super-admin', 'product-events'),
  join(components, 'super-admin', 'cms-intelligence'),
  // Rodada 8: Publicidade, Leads (CRM), Conversao por Canal, Conteudo Institucional e Meu Perfil.
  join(components, 'super-admin', 'publicidade'),
  join(components, 'super-admin', 'leads'),
  join(components, 'super-admin', 'conversao'),
  join(components, 'super-admin', 'institucional'),
  join(components, 'perfil'),
  // Rodada 9: Exportacoes (Gerenciar, Nova, Detalhes), Contratos (Novos, Ativos, Templates), Catalogo de Produtos e Lotes.
  join(components, 'exportacao', 'exportacao-lista'),
  join(components, 'exportacao', 'exportacao-form'),
  join(components, 'exportacao', 'exportacao-detalhes'),
  join(components, 'contratos'),
  join(components, 'produtos', 'catalogo'),
  join(components, 'lotes'),
  join(root, 'src', 'app', 'services', 'exportacao'),
  // Rodada 10: varredura do frontend inteiro (home deslogada, home logada, menu e toolbars) e serviços legados.
  join(root, 'src', 'app'),
  join(root, 'src', 'services'),
];

const EXTENSIONS = /\.(ts|html)$/;
const SKIP_FILE = /\.(spec|test)\.ts$/;

const rules = [
  { name: 'Math.random', re: /Math\.random/ },
  { name: 'console.log', re: /console\.log/ },
  { name: 'Mock', re: /\bMock\w*/ },
  { name: '*MockService', re: /\w*MockService\b/ },
];

function* walk(path) {
  if (statSync(path).isFile()) {
    if (EXTENSIONS.test(path) && !SKIP_FILE.test(path)) yield path;
    return;
  }
  for (const entry of readdirSync(path)) {
    yield* walk(join(path, entry));
  }
}

const findings = [];
for (const target of targets) {
  if (!existsSync(target)) {
    console.warn(`[check-no-mocks] caminho não encontrado: ${relative(root, target)}`);
    continue;
  }
  for (const file of walk(target)) {
    const lines = readFileSync(file, 'utf8').split(/\r?\n/);
    lines.forEach((line, i) => {
      for (const { name, re } of rules) {
        if (re.test(line)) {
          findings.push(`${relative(root, file)}:${i + 1}  [${name}]  ${line.trim()}`);
          break;
        }
      }
    });
  }
}

if (findings.length > 0) {
  console.error(`[check-no-mocks] ${findings.length} ocorrência(s) de mock encontrada(s):`);
  for (const f of findings) console.error('  ' + f);
  process.exit(1);
}
console.log(
  '[check-no-mocks] OK: nenhum mock nas telas de Embarques, Portos, Transportadoras, Navios, Containers, Licenças, Regulamentações, Due Diligence, Sanções, Criar Dashboard, Meus Dashboards, Dashboards Compartilhados, Construtor de Telas, Automação, Clientes Visão 360, Contatos, Oportunidades, Fornecedores, ESG, Command Center, Notificações, Marketplace, Conhecimento, Data Explorer, Relatórios (Exportações, Rentabilidade, Compliance, Logístico), Configurações, Auditoria, Perfis de Acesso, Equipe, SaaS Command Center, Eventos de Produto, CMS Intelligence, Publicidade, Leads, Conversão por Canal, Institucional, Meu Perfil, Exportações, Contratos, Templates, Catálogo de Produtos, Controle de Lotes e Rastreabilidade; rodada 10: todo o src/app e src/services.',
);
