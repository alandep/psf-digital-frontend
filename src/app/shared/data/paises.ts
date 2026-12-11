/** País (ISO 3166-1 alfa-2) com o DDI usado para normalizar telefones internacionais. */
export interface Pais { codigo: string; nome: string; ddi: string; }

/** Países mais comuns para clientes e parceiros de exportação. O Brasil vem primeiro; os demais em ordem alfabética. */
export const PAISES: Pais[] = [
  { codigo: 'BR', nome: 'Brasil', ddi: '55' },
  ...[
    { codigo: 'ZA', nome: 'África do Sul', ddi: '27' }, { codigo: 'DE', nome: 'Alemanha', ddi: '49' },
    { codigo: 'SA', nome: 'Arábia Saudita', ddi: '966' }, { codigo: 'AR', nome: 'Argentina', ddi: '54' },
    { codigo: 'AU', nome: 'Austrália', ddi: '61' }, { codigo: 'AT', nome: 'Áustria', ddi: '43' },
    { codigo: 'BE', nome: 'Bélgica', ddi: '32' }, { codigo: 'BO', nome: 'Bolívia', ddi: '591' },
    { codigo: 'CA', nome: 'Canadá', ddi: '1' }, { codigo: 'CL', nome: 'Chile', ddi: '56' },
    { codigo: 'CN', nome: 'China', ddi: '86' }, { codigo: 'CO', nome: 'Colômbia', ddi: '57' },
    { codigo: 'KR', nome: 'Coreia do Sul', ddi: '82' }, { codigo: 'DK', nome: 'Dinamarca', ddi: '45' },
    { codigo: 'EG', nome: 'Egito', ddi: '20' }, { codigo: 'AE', nome: 'Emirados Árabes Unidos', ddi: '971' },
    { codigo: 'SK', nome: 'Eslováquia', ddi: '421' }, { codigo: 'ES', nome: 'Espanha', ddi: '34' },
    { codigo: 'US', nome: 'Estados Unidos', ddi: '1' }, { codigo: 'FI', nome: 'Finlândia', ddi: '358' },
    { codigo: 'FR', nome: 'França', ddi: '33' }, { codigo: 'GR', nome: 'Grécia', ddi: '30' },
    { codigo: 'NL', nome: 'Holanda (Países Baixos)', ddi: '31' }, { codigo: 'HU', nome: 'Hungria', ddi: '36' },
    { codigo: 'IN', nome: 'Índia', ddi: '91' }, { codigo: 'ID', nome: 'Indonésia', ddi: '62' },
    { codigo: 'IE', nome: 'Irlanda', ddi: '353' }, { codigo: 'IL', nome: 'Israel', ddi: '972' },
    { codigo: 'IT', nome: 'Itália', ddi: '39' }, { codigo: 'JP', nome: 'Japão', ddi: '81' },
    { codigo: 'MY', nome: 'Malásia', ddi: '60' }, { codigo: 'MA', nome: 'Marrocos', ddi: '212' },
    { codigo: 'MX', nome: 'México', ddi: '52' }, { codigo: 'NG', nome: 'Nigéria', ddi: '234' },
    { codigo: 'NO', nome: 'Noruega', ddi: '47' }, { codigo: 'PY', nome: 'Paraguai', ddi: '595' },
    { codigo: 'PE', nome: 'Peru', ddi: '51' }, { codigo: 'PL', nome: 'Polônia', ddi: '48' },
    { codigo: 'PT', nome: 'Portugal', ddi: '351' }, { codigo: 'GB', nome: 'Reino Unido', ddi: '44' },
    { codigo: 'CZ', nome: 'República Tcheca', ddi: '420' }, { codigo: 'RO', nome: 'Romênia', ddi: '40' },
    { codigo: 'RU', nome: 'Rússia', ddi: '7' }, { codigo: 'SG', nome: 'Singapura', ddi: '65' },
    { codigo: 'SE', nome: 'Suécia', ddi: '46' }, { codigo: 'CH', nome: 'Suíça', ddi: '41' },
    { codigo: 'TH', nome: 'Tailândia', ddi: '66' }, { codigo: 'TW', nome: 'Taiwan', ddi: '886' },
    { codigo: 'TR', nome: 'Turquia', ddi: '90' }, { codigo: 'UY', nome: 'Uruguai', ddi: '598' },
    { codigo: 'VN', nome: 'Vietnã', ddi: '84' }
  ]
];

export function nomePais(codigo: string | null | undefined): string {
  return PAISES.find((p) => p.codigo === codigo)?.nome ?? (codigo || '—');
}

/**
 * Telefone internacional normalizado para "+DDI número". Se o usuário não digitou "+", o DDI do país é prefixado
 * (para o Brasil, um número já iniciado por 55 com 12-13 dígitos é mantido). Vazio vira null.
 */
export function telefoneInternacional(valor: string | null | undefined, pais: string | null | undefined): string | null {
  const t = (valor ?? '').trim();
  const digitos = t.replace(/\D/g, '');
  if (!digitos) { return null; }
  if (t.startsWith('+')) { return '+' + digitos; }
  const ddi = PAISES.find((p) => p.codigo === pais)?.ddi ?? '55';
  if (digitos.startsWith(ddi) && digitos.length > ddi.length + 8) { return '+' + digitos; }
  return '+' + ddi + digitos;
}

/** Exibição amigável de "+5513991159624" → "+55 (13) 99115-9624"; outros países ficam "+DDI número". */
export function formatarTelefone(t: string | null | undefined): string {
  if (!t) { return '—'; }
  const d = t.replace(/\D/g, '');
  const br = d.startsWith('55') ? d.slice(2) : null;
  if (br && br.length === 11) { return `+55 (${br.slice(0, 2)}) ${br.slice(2, 7)}-${br.slice(7)}`; }
  if (br && br.length === 10) { return `+55 (${br.slice(0, 2)}) ${br.slice(2, 6)}-${br.slice(6)}`; }
  const p = [...PAISES].sort((a, b) => b.ddi.length - a.ddi.length).find((x) => d.startsWith(x.ddi));
  return p ? `+${p.ddi} ${d.slice(p.ddi.length)}` : '+' + d;
}
