import { LegalDocument } from '../../../../types/saas-billing';

/**
 * Versões publicadas dos documentos legais exibidos no site. O texto vigente está nos templates de Termos e
 * Privacidade; ao alterar o texto, atualize a versão e a data de vigência aqui.
 */
export const LEGAL_DOCUMENTS: LegalDocument[] = [
  { type: 'TERMS', version: '1.0', effectiveAt: new Date('2025-01-01T00:00:00-03:00'), title: 'Termos de Uso e Licenciamento SaaS do EIP' },
  { type: 'PRIVACY', version: '1.0', effectiveAt: new Date('2025-01-01T00:00:00-03:00'), title: 'Política de Privacidade e Proteção de Dados' },
  { type: 'DPA', version: '1.0', effectiveAt: new Date('2025-01-01T00:00:00-03:00'), title: 'Anexo de Tratamento de Dados Pessoais (DPA)' }
];
