import { RespostaIa } from './conhecimento-http.service';

/**
 * Ajuda do EIP: as perguntas de "como usar o sistema" vão para o "Pergunte à Central"
 * (POST /bff/conhecimento/perguntar), que responde com base nos artigos da Central,
 * incluindo a base de conhecimento do EIP (docs/ia/base-conhecimento-eip.md).
 */

/** Há resposta útil da Central? Sem artigos relacionados, o chamador usa o chat genérico. */
export function respostaUtil(r: RespostaIa | null | undefined): r is RespostaIa {
  return !!r && Array.isArray(r.fontes) && r.fontes.length > 0 && !!r.resposta?.trim();
}

/** Texto puro com a lista de fontes no fim. */
export function textoAjuda(r: RespostaIa): string {
  const fontes = r.fontes.map((f, i) => `[${i + 1}] ${f.titulo}`).join('\n');
  return `${r.resposta.trim()}\n\nFontes (Central de Conhecimento):\n${fontes}`;
}

/** HTML seguro: escapa o texto da IA, converte **negrito** e quebras de linha. */
export function htmlAjuda(r: RespostaIa): string {
  return escapar(textoAjuda(r))
    .replace(/\*\*([^*\n]+)\*\*/g, '<strong>$1</strong>')
    .replace(/\n/g, '<br>');
}

function escapar(v: string): string {
  return v
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}
