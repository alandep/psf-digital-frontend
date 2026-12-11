import { Pipe, PipeTransform } from '@angular/core';

/** Escapa HTML; o resultado só recebe as tags geradas abaixo (e o Angular ainda sanitiza o [innerHTML]). */
function esc(s: string): string {
  return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

function inline(s: string): string {
  return esc(s).replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>').replace(/`([^`]+)`/g, '<code>$1</code>');
}

/**
 * Markdown mínimo para artigos da Central de Conhecimento: títulos (##, ###), listas (-, 1.), negrito, código inline
 * e parágrafos. Sem HTML livre nem links: o texto é escapado antes de formatar.
 */
@Pipe({ name: 'markdownSimples', standalone: true })
export class MarkdownSimplesPipe implements PipeTransform {
  transform(md: string | null | undefined): string {
    if (!md) return '';
    const out: string[] = [];
    let lista: 'ul' | 'ol' | null = null;
    const fechar = () => { if (lista) { out.push(`</${lista}>`); lista = null; } };
    for (const bruta of md.replace(/\r/g, '').split('\n')) {
      const l = bruta.trimEnd();
      let m: RegExpMatchArray | null;
      if (!l.trim()) { fechar(); continue; }
      if ((m = l.match(/^(#{1,3})\s+(.*)$/))) { fechar(); const n = Math.min(4, m[1].length + 2); out.push(`<h${n}>${inline(m[2])}</h${n}>`); continue; }
      if ((m = l.match(/^\s*[-*]\s+(.*)$/))) { if (lista !== 'ul') { fechar(); out.push('<ul>'); lista = 'ul'; } out.push(`<li>${inline(m[1])}</li>`); continue; }
      if ((m = l.match(/^\s*\d+\.\s+(.*)$/))) { if (lista !== 'ol') { fechar(); out.push('<ol>'); lista = 'ol'; } out.push(`<li>${inline(m[1])}</li>`); continue; }
      fechar();
      out.push(`<p>${inline(l)}</p>`);
    }
    fechar();
    return out.join('');
  }
}
