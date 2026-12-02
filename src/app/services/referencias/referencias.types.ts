/** Item bruto de GET /bff/referencias/portos. */
export interface PortoReferencia {
  codigo: string;
  nome: string;
  pais: string | null;
  modal: string | null;
  origem: 'REFERENCIA' | 'EMPRESA';
}

/** Item de GET /bff/referencias/{incoterms|modais|unidades|moedas}. */
export interface CodigoDescricao {
  codigo: string;
  descricao: string;
}

export type TipoPorto = 'ORIGEM' | 'DESTINO';

/** Opção de combo: `value` é o que vai para o formulário; `nome (codigo)` é o que o usuário vê. */
export interface RefOption {
  value: string;
  nome: string;
  codigo?: string | null;
}

/** Texto exibido de uma opção: `nome (código)`. */
export function refLabel(o: RefOption | null | undefined): string {
  if (!o) return '';
  return o.codigo && o.codigo !== o.nome ? `${o.nome} (${o.codigo})` : o.nome;
}
