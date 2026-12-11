import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ResultadoPreenchimentoIa } from '../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { RefOption } from '../referencias/referencias.types';
import { params, tratarErro } from '../http-erro';

export type Estagio = 'PROSPECCAO' | 'QUALIFICACAO' | 'PROPOSTA' | 'NEGOCIACAO' | 'GANHA' | 'PERDIDA';
export const ESTAGIOS: Estagio[] = ['PROSPECCAO', 'QUALIFICACAO', 'PROPOSTA', 'NEGOCIACAO', 'GANHA', 'PERDIDA'];
export const ESTAGIO_LABEL: Record<Estagio, string> = {
  PROSPECCAO: 'Prospecção', QUALIFICACAO: 'Qualificação', PROPOSTA: 'Proposta', NEGOCIACAO: 'Negociação', GANHA: 'Ganho', PERDIDA: 'Perdido',
};
export const ESTAGIO_COR: Record<Estagio, string> = {
  PROSPECCAO: '#90caf9', QUALIFICACAO: '#64b5f6', PROPOSTA: '#42a5f5', NEGOCIACAO: '#1e88e5', GANHA: '#4caf50', PERDIDA: '#ef5350',
};
export const PROBABILIDADE_PADRAO: Record<Estagio, number> = {
  PROSPECCAO: 10, QUALIFICACAO: 25, PROPOSTA: 50, NEGOCIACAO: 75, GANHA: 100, PERDIDA: 0,
};
export const MOEDAS = ['USD', 'EUR', 'BRL', 'CNY', 'GBP', 'JPY'];

export interface Oportunidade {
  id: string; titulo: string; clienteId: string | null; clienteNome: string | null; valor: number | null; moeda: string;
  probabilidade: number | null; estagio: Estagio; fechamentoPrevisto: string | null; responsavelId: string | null;
  responsavelNome: string | null; produtoId: string | null; produtoNome: string | null; descricao: string | null;
  motivoPerda: string | null; version: number; criadaEm: string; atualizadaEm: string;
}
export interface OportunidadeEntrada {
  titulo: string; clienteId: string; valor: number; moeda: string; probabilidade: number | null; estagio: Estagio;
  fechamentoPrevisto: string | null; responsavelId: string | null; produtoId: string | null; descricao: string | null;
  motivoPerda: string | null; version?: number;
}
export interface EtapaPipeline { estagio: Estagio; quantidade: number; valorUsd: number; }
export interface ResumoPipeline {
  total: number; pipelineAbertoUsd: number; previsaoPonderadaUsd: number; ganhoUsd: number; taxaConversao: number | null;
  atrasadas: number; etapas: EtapaPipeline[]; semUsd: number;
}
export interface OpcoesPipeline { clientes: RefOption[]; responsaveis: RefOption[]; produtos: RefOption[]; }
export interface PipelineFiltro { q?: string; estagio?: string; responsavelId?: string; clienteId?: string; }

/** Cliente real de /bff/clientes/oportunidades. Sem mock. */
@Injectable({ providedIn: 'root' })
export class PipelineHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/clientes/oportunidades`;
  private readonly erro = tratarErro('Oportunidades', 'Oportunidade não encontrada.');

  listar(f: PipelineFiltro): Observable<Oportunidade[]> { return this.http.get<Oportunidade[]>(this.api, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  resumo(f: PipelineFiltro): Observable<ResumoPipeline> { return this.http.get<ResumoPipeline>(`${this.api}/resumo`, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  opcoes(): Observable<OpcoesPipeline> { return this.http.get<OpcoesPipeline>(`${this.api}/opcoes`).pipe(catchError(this.erro)); }
  criar(o: OportunidadeEntrada): Observable<Oportunidade> { return this.http.post<Oportunidade>(this.api, o).pipe(catchError(this.erro)); }
  atualizar(id: string, o: OportunidadeEntrada): Observable<Oportunidade> {
    return this.http.put<Oportunidade>(`${this.api}/${encodeURIComponent(id)}`, o).pipe(catchError(this.erro));
  }
  mover(id: string, estagio: Estagio, version: number, motivoPerda?: string | null): Observable<Oportunidade> {
    return this.http.post<Oportunidade>(`${this.api}/${encodeURIComponent(id)}/estagio`, { estagio, version, motivoPerda }).pipe(catchError(this.erro));
  }
  remover(id: string): Observable<void> { return this.http.delete<void>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro)); }
  porTexto(texto: string): Observable<ResultadoPreenchimentoIa> {
    return this.http.post<ResultadoPreenchimentoIa>(`${this.api}/ia/texto`, { texto }).pipe(catchError(this.erro));
  }
  relatorio(tipo: 'csv' | 'pdf', f: PipelineFiltro): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.${tipo}`, { params: params({ ...f }), responseType: 'blob' }).pipe(catchError(this.erro));
  }
}
