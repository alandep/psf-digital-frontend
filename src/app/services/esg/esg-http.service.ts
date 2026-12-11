import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ResultadoPreenchimentoIa } from '../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { RefOption } from '../referencias/referencias.types';
import { params, tratarErro } from '../http-erro';

export type TipoCertificacaoEsg = 'ORGANICO' | 'FAIR_TRADE' | 'RAINFOREST' | 'CARBON_NEUTRAL' | 'ISO_14001' | 'BONSUCRO' | 'RTRS' | 'UTZ' | 'GLOBALGAP' | 'OUTRA';
export const TIPO_CERT_LABEL: Record<TipoCertificacaoEsg, string> = {
  ORGANICO: 'Orgânico', FAIR_TRADE: 'Fair Trade', RAINFOREST: 'Rainforest Alliance', CARBON_NEUTRAL: 'Carbon Neutral',
  ISO_14001: 'ISO 14001', BONSUCRO: 'Bonsucro', RTRS: 'RTRS (Soja Responsável)', UTZ: 'UTZ', GLOBALGAP: 'GLOBALG.A.P.', OUTRA: 'Outra',
};
export type Rastreabilidade = 'COMPLETA' | 'PARCIAL' | 'NAO_RASTREADA';
export const RASTREIO_LABEL: Record<Rastreabilidade, string> = { COMPLETA: 'Completa', PARCIAL: 'Parcial', NAO_RASTREADA: 'Não rastreada' };
export const FATIA_LABEL: Record<string, string> = { PRODUCAO: 'Produção', TRANSPORTE: 'Transporte internacional' };
export const FONTE_MASSA_LABEL: Record<string, string> = {
  PACKING_LIST: 'peso líquido do packing list', BL: 'peso bruto do BL', EMBARQUE: 'quantidade do embarque', ITENS: 'itens da exportação',
};

export interface OperacaoEsg {
  exportId: string; referencia: string; cliente: string | null; produto: string | null; ncm: string | null; destinoCodigo: string | null;
  destino: string | null; modal: string | null; portoOrigem: string | null; portoDestino: string | null; massaKg: number | null;
  fonteMassa: string | null; producaoKg: number | null; transporteKg: number | null; pegadaKg: number | null; fatorGenerico: boolean;
  distanciaKm: number; rastreabilidade: Rastreabilidade; itensRastreabilidade: number; temInvoice: boolean; temPackingList: boolean;
  temBl: boolean; temCertificado: boolean; certificacoes: TipoCertificacaoEsg[]; score: number; rating: string;
}
export interface PainelEsg {
  pegadaTotalKg: number; rastreabilidadePct: number | null; certificacoesAtivas: number; scoreMedio: number | null; ratingMedio: string | null;
  operacoes: number; operacoesSemMassa: number; operacoesFatorGenerico: number; emissoes: { categoria: string; kg: number; percentual: number }[];
}
export interface CertificacaoEsg {
  id: string; tipo: TipoCertificacaoEsg; emissor: string; numero: string; validoDe: string; validoAte: string; exportId: string | null;
  exportReferencia: string | null; produtoId: string | null; produtoNome: string | null; observacoes: string | null; version: number;
}
export interface CertificacaoEntrada {
  tipo: TipoCertificacaoEsg; emissor: string; numero: string; validoDe: string; validoAte: string; exportId: string | null;
  produtoId: string | null; observacoes?: string | null; version?: number;
}
export interface OpcoesEsg { tipos: TipoCertificacaoEsg[]; exportacoes: RefOption[]; produtos: RefOption[]; }
export interface EsgFiltro { q?: string; rating?: string; rastreabilidade?: string; certificacao?: string; }

/** Cliente real de /bff/esg/sustentabilidade. Sem mock. */
@Injectable({ providedIn: 'root' })
export class EsgHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/esg/sustentabilidade`;
  private readonly erro = tratarErro('ESG', 'Certificação não encontrada.');

  painel(f: EsgFiltro): Observable<PainelEsg> { return this.http.get<PainelEsg>(`${this.api}/painel`, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  operacoes(f: EsgFiltro): Observable<OperacaoEsg[]> { return this.http.get<OperacaoEsg[]>(`${this.api}/operacoes`, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  certificacoes(): Observable<CertificacaoEsg[]> { return this.http.get<CertificacaoEsg[]>(`${this.api}/certificacoes`).pipe(catchError(this.erro)); }
  opcoes(): Observable<OpcoesEsg> { return this.http.get<OpcoesEsg>(`${this.api}/opcoes`).pipe(catchError(this.erro)); }
  criar(c: CertificacaoEntrada): Observable<CertificacaoEsg> { return this.http.post<CertificacaoEsg>(`${this.api}/certificacoes`, c).pipe(catchError(this.erro)); }
  atualizar(id: string, c: CertificacaoEntrada): Observable<CertificacaoEsg> {
    return this.http.put<CertificacaoEsg>(`${this.api}/certificacoes/${encodeURIComponent(id)}`, c).pipe(catchError(this.erro));
  }
  remover(id: string): Observable<void> { return this.http.delete<void>(`${this.api}/certificacoes/${encodeURIComponent(id)}`).pipe(catchError(this.erro)); }
  porDocumento(file: File): Observable<ResultadoPreenchimentoIa> {
    const fd = new FormData();
    fd.append('file', file, file.name);
    return this.http.post<ResultadoPreenchimentoIa>(`${this.api}/certificacoes/ia/documento`, fd).pipe(catchError(this.erro));
  }
  porTexto(texto: string): Observable<ResultadoPreenchimentoIa> {
    return this.http.post<ResultadoPreenchimentoIa>(`${this.api}/certificacoes/ia/texto`, { texto }).pipe(catchError(this.erro));
  }
  relatorio(tipo: 'csv' | 'pdf', f: EsgFiltro): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.${tipo}`, { params: params({ ...f }), responseType: 'blob' }).pipe(catchError(this.erro));
  }
}
