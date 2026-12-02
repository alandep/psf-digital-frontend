import { Observable } from 'rxjs';
import { RefOption, TipoPorto } from './referencias.types';

/** Cadastros de referência (docs/re-contract.md, seção A). Todas as listas vêm em cache. */
export interface IReferenciasService {
  /** País: value = nome em pt-BR (padrão do app), código = ISO2. */
  paises(): Observable<RefOption[]>;
  /** Porto: value = UN/LOCODE. */
  portos(tipo?: TipoPorto, pais?: string): Observable<RefOption[]>;
  incoterms(): Observable<RefOption[]>;
  modais(): Observable<RefOption[]>;
  unidades(): Observable<RefOption[]>;
  moedas(): Observable<RefOption[]>;
  /** Importador/cliente: value = nome; código = documento, quando houver. */
  importadores(): Observable<RefOption[]>;
  /** Produto do catálogo: value = nome; código = NCM. */
  produtos(): Observable<RefOption[]>;
}
