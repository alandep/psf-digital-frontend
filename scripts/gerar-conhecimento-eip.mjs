#!/usr/bin/env node
// Gera a migração Flyway com a base de conhecimento do EIP (docs/ia/base-conhecimento-eip.md) como artigos
// globais da Central de Conhecimento (conhecimento_artigo_global). O "Pergunte à Central" e o Assistente usam
// esses artigos como fonte. Cada artigo tem no máximo LIMITE caracteres, porque a Central envia à IA no máximo
// 4.000 caracteres por artigo.
//
// Uso: node scripts/gerar-conhecimento-eip.mjs V104
// Para publicar uma nova versão da base, edite o .md e gere uma nova migração (V1xx): os artigos com id
// 00000000-0000-0000-0000-00000000bNNN são apagados e recriados.
import { readFileSync, writeFileSync } from 'node:fs';
import { join, resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const versao = process.argv[2];
if (!/^V\d+$/.test(versao ?? '')) {
  console.error('Informe a versão da migração, ex.: node scripts/gerar-conhecimento-eip.mjs V104');
  process.exit(1);
}
const LIMITE = 3800;
const md = readFileSync(join(root, 'docs', 'ia', 'base-conhecimento-eip.md'), 'utf8').replace(/\r\n/g, '\n');

/** Metadados por seção (número do "## N."). */
const META = {
  1: { tipo: 'DOCUMENTACAO', nivel: 'BASICO', rota: '/home-logged', tags: 'menu,módulos,navegação,onde fica,telas,sanduíche' },
  2: { tipo: 'DOCUMENTACAO', nivel: 'BASICO', rota: '/home-logged/produtos/catalogo',
    tags: 'cadastros,pré-requisitos,antes de exportar,importador,cliente,produto,NCM,obrigatório' },
  3: { tipo: 'DOCUMENTACAO', nivel: 'BASICO', rota: '/home-logged/exportacao/novo',
    tags: 'exportação,nova exportação,como fazer,campos obrigatórios,passo a passo,pedido,exportar' },
  4: { tipo: 'DOCUMENTACAO', nivel: 'INTERMEDIARIO', rota: '/home-logged/documentos/due',
    tags: 'documentos,DU-E,invoice,packing list,bill of lading,BL,certificados,status,obrigatórios' },
  5: { tipo: 'DOCUMENTACAO', nivel: 'INTERMEDIARIO', rota: '/home-logged/exportacoes/gerenciar',
    tags: 'pendências,conformidade,risco,bloqueante,completude,aviso' },
  6: { tipo: 'DOCUMENTACAO', nivel: 'INTERMEDIARIO', rota: '/home-logged/documentos/certificados',
    tags: 'certificados obrigatórios,documentos obrigatórios,fitossanitário,sanitário,origem,NCM,país,MAPA' },
  7: { tipo: 'DOCUMENTACAO', nivel: 'INTERMEDIARIO', rota: '/home-logged/logistica/embarque',
    tags: 'embarque,container,logística,ETD,ETA,navio' },
  8: { tipo: 'BOAS_PRATICAS', nivel: 'INTERMEDIARIO', rota: '/home-logged/exportacoes/gerenciar',
    tags: 'café,EUA,Estados Unidos,documentos obrigatórios,exportar,FDA,toneladas,exemplo,produto para país' },
  9: { tipo: 'DOCUMENTACAO', nivel: 'BASICO', rota: null, tags: 'guia rápido,campos obrigatórios' },
  10: { tipo: 'DOCUMENTACAO', nivel: 'BASICO', rota: '/home-logged/ai-operations/dashboard',
    tags: 'IA,inteligência artificial,OCR,preencher com IA,assistente,cota' },
  11: { tipo: 'DOCUMENTACAO', nivel: 'INTERMEDIARIO', rota: '/home-logged/integracoes/siscomex',
    tags: 'Siscomex,MAPA,integrações,Portal Único,DU-E,somente leitura' },
  12: { tipo: 'FAQ', nivel: 'BASICO', rota: '/home-logged/admin/perfis-acesso',
    tags: 'conta,login,senha,acesso,perfil,assinatura,trial,menu,cadastro' },
  13: { tipo: 'FAQ', nivel: 'BASICO', rota: null, tags: 'faq,dúvidas' },
  14: { tipo: 'DOCUMENTACAO', nivel: 'BASICO', rota: null, tags: 'glossário,termos,siglas,DU-E,NCM,Incoterm' },
};

/** Rota e tags dos subitens do Guia rápido (seção 9), pela palavra inicial do título. */
const GUIA = {
  Contratos: ['/home-logged/contratos/novo', 'contratos,templates,contrato de venda'],
  Produtos: ['/home-logged/produtos/catalogo', 'produtos,catálogo,NCM,certificações'],
  Lotes: ['/home-logged/lotes/controle', 'lotes,rastreabilidade,safra,armazém'],
  'Logística': ['/home-logged/logistica/portos', 'portos,transportadoras,navios,containers,logística'],
  Financeiro: ['/home-logged/financeiro/cambio', 'financeiro,câmbio,pagamentos,contas a receber,trade finance,carta de crédito,hedge'],
  Compliance: ['/home-logged/compliance/licencas', 'compliance,licenças,regulamentações,due diligence,sanções,KYC'],
  Rentabilidade: ['/home-logged/rentabilidade/simulador', 'rentabilidade,simulador,cenários,margem,custos'],
  'Clientes/CRM': ['/home-logged/clientes/visao-360', 'clientes,CRM,contatos,oportunidades,fornecedores,importador'],
  ESG: ['/home-logged/esg/sustentabilidade', 'ESG,sustentabilidade,carbono'],
  Dashboards: ['/home-logged/dashboards/criar', 'dashboards,automação,construtor de telas,data explorer,relatórios'],
  Intelligence: ['/home-logged/intelligence/watchlist', 'intelligence,watchlist,alertas,notificações,conhecimento'],
  'Administração': ['/home-logged/admin/usuarios', 'administração,usuários,equipe,perfis,assinatura,empresas,auditoria'],
};

const secoes = md.split(/\n(?=## \d+\.)/).slice(1).map((s) => {
  const [cab, ...resto] = s.split('\n');
  const m = cab.match(/^## (\d+)\.\s*(.+)$/);
  return { n: Number(m[1]), titulo: m[2].replace(/\s*\(use como prompt de sistema\)/, '').trim(), corpo: resto.join('\n').replace(/\n---\s*$/, '').trim() };
});

const artigos = [];
const add = (titulo, conteudo, meta, extraTags = '', rota = undefined) => {
  const c = conteudo.trim();
  if (c.length > LIMITE) throw new Error(`Artigo "${titulo}" com ${c.length} caracteres (máx. ${LIMITE})`);
  artigos.push({ titulo, conteudo: c, tipo: meta.tipo, nivel: meta.nivel, rota: rota === undefined ? meta.rota : rota,
    tags: [meta.tags, extraTags].filter(Boolean).join(',') });
};
const subsecoes = (corpo) => {
  const partes = corpo.split(/\n(?=### )/);
  const intro = partes[0].startsWith('### ') ? '' : partes.shift();
  return { intro: intro.trim(), subs: partes.map((p) => ({ titulo: p.split('\n')[0].replace(/^###\s*/, '').trim(), texto: p.trim() })) };
};

for (const s of secoes) {
  if (s.n === 0) continue; // instruções para a IA: vão no prompt do backend, não viram artigo
  const meta = META[s.n];
  if (!meta) throw new Error(`Seção ${s.n} sem metadados`);
  if (s.n === 9) {
    for (const sub of subsecoes(s.corpo).subs) {
      const chave = Object.keys(GUIA).find((k) => sub.titulo.startsWith(k));
      const [rota, tags] = GUIA[chave] ?? [null, ''];
      add(`Guia rápido: ${sub.titulo}`, sub.texto.replace(/^### .+\n/, ''), meta, tags, rota);
    }
    continue;
  }
  if (s.n === 13) {
    const blocos = s.corpo.split(/\n(?=\*\*[^*]+\*\*\n)/).map((b) => b.trim()).filter((b) => b.startsWith('**'));
    for (const b of blocos) {
      const pergunta = b.match(/^\*\*(.+?)\*\*/)[1].trim();
      const resposta = b.replace(/^\*\*.+?\*\*\n/, '').trim();
      const palavras = pergunta.toLowerCase().replace(/[^\p{L}\p{N}\s-]/gu, ' ').split(/\s+/).filter((w) => w.length > 3).slice(0, 6);
      add(`FAQ: ${pergunta}`, resposta, meta, palavras.join(','));
    }
    continue;
  }
  if (s.corpo.length <= LIMITE) {
    add(s.titulo, s.corpo, meta);
    continue;
  }
  // Seção longa: agrupa subseções em partes de até LIMITE caracteres.
  const { intro, subs } = subsecoes(s.corpo);
  let atual = intro ? [intro] : [];
  let nomes = [];
  const partes = [];
  const fechar = () => {
    if (!nomes.length && !atual.length) return;
    partes.push({ texto: atual.join('\n\n'), nomes: nomes.slice() });
    atual = [];
    nomes = [];
  };
  for (const sub of subs) {
    if (atual.join('\n\n').length + sub.texto.length + 2 > LIMITE) fechar();
    atual.push(sub.texto);
    nomes.push(sub.titulo.replace(/\s*\(.*\)$/, '').replace(/^[^:]*:\s*/, ''));
  }
  fechar();
  partes.forEach((p, k) => add(`${s.titulo} (parte ${k + 1} de ${partes.length})`, p.texto, meta, p.nomes.join(',')));
}

const resumo = (c) => {
  const linha = c.split('\n').map((l) => l.trim())
    .find((l) => l && !l.startsWith('#') && !l.startsWith('|') && !/^[-*]\s*$/.test(l)) ?? '';
  const t = linha.replace(/^[-*\d.]+\s*/, '').replace(/\*\*/g, '');
  return t.length > 250 ? t.slice(0, 247) + '...' : t;
};
const sql = (v) => (v == null ? 'NULL' : "E'" + v.replace(/\\/g, '\\\\').replace(/'/g, "''").replace(/\n/g, '\\n') + "'");
const uuid = (i) => `00000000-0000-0000-0000-00000000b${String(i + 1).padStart(3, '0')}`;

const linhas = artigos.map((a, i) => `(${sql(uuid(i))}::uuid, ${sql(a.tipo)}, ${sql(a.titulo.slice(0, 160))}, ${sql(resumo(a.conteudo))},\n ${sql(a.conteudo)},\n ${sql(a.nivel)}, 'Equipe EIP', ${sql(a.tags)}, ${sql(a.rota)})`);
const saida = `-- Base de conhecimento do EIP para a IA de atendimento (gerada por scripts/gerar-conhecimento-eip.mjs
-- a partir de docs/ia/base-conhecimento-eip.md; não edite à mão). ${artigos.length} artigos globais da Central de Conhecimento.
DELETE FROM conhecimento_artigo_global WHERE id::text LIKE '00000000-0000-0000-0000-00000000b%';
INSERT INTO conhecimento_artigo_global (id, tipo, titulo, resumo, conteudo, nivel, autor, tags, rota) VALUES
${linhas.join(',\n')};
`;
const destino = join(root, 'backend', 'src', 'main', 'resources', 'db', 'migration', `${versao}__conhecimento_base_eip.sql`);
writeFileSync(destino, saida);
console.log(`${artigos.length} artigos gravados em ${destino}`);
for (const a of artigos) console.log(`  ${String(a.conteudo.length).padStart(4)}  ${a.tipo.padEnd(13)} ${a.titulo}`);
