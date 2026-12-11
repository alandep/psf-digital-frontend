import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { params, tratarErro } from '../http-erro';

export type TipoArtigo = 'DOCUMENTACAO' | 'FAQ' | 'VIDEO' | 'BOAS_PRATICAS';
export type NivelArtigo = 'BASICO' | 'INTERMEDIARIO' | 'AVANCADO';
export const TIPO_ARTIGO_LABEL: Record<string, string> = { DOCUMENTACAO: 'Documentação', FAQ: 'FAQ', VIDEO: 'Vídeo Tutorial', BOAS_PRATICAS: 'Boas Práticas' };
export const TIPO_ARTIGO_ICONE: Record<string, string> = { DOCUMENTACAO: 'description', FAQ: 'help', VIDEO: 'play_circle', BOAS_PRATICAS: 'star' };
export const NIVEL_LABEL: Record<string, string> = { BASICO: 'Básico', INTERMEDIARIO: 'Intermediário', AVANCADO: 'Avançado' };

export interface Artigo {
  id: string; global: boolean; tipo: TipoArtigo; titulo: string; resumo: string; nivel: NivelArtigo; autor: string; tags: string[];
  videoUrl: string | null; rota: string | null; origem: 'MANUAL' | 'IA'; views: number; rating: number; avaliacoes: number;
  version: number; atualizadoEm: string;
}
export interface ArtigoDetalhe { artigo: Artigo; conteudo: string; minhaNota: number | null; relacionados: Artigo[]; }
export interface ConhecimentoKpis { artigos: number; faqs: number; tutoriais: number; ratingMedio: number | null; }
export interface Destaques { maisAcessados: Artigo[]; recentes: Artigo[]; }
export interface RespostaIa { resposta: string; origem: 'IA' | 'BUSCA'; fontes: { id: string; titulo: string; tipo: TipoArtigo }[]; }
export interface RascunhoIa { tipo: TipoArtigo; titulo: string; resumo: string; conteudo: string; nivel: NivelArtigo; tags: string; origem: string; avisos: string[]; }
export interface ArtigoEntrada {
  tipo: TipoArtigo; titulo: string; resumo: string; conteudo: string; nivel: NivelArtigo; autor?: string | null; tags?: string | null;
  videoUrl?: string | null; origem?: string; version?: number;
}

/** Cliente real de /bff/conhecimento. Sem mock. */
@Injectable({ providedIn: 'root' })
export class ConhecimentoHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/conhecimento`;
  private readonly erro = tratarErro('Central de Conhecimento', 'Artigo não encontrado.');

  artigos(f: { q?: string; tipo?: string; nivel?: string }): Observable<Artigo[]> {
    return this.http.get<Artigo[]>(`${this.api}/artigos`, { params: params({ ...f }) }).pipe(catchError(this.erro));
  }
  kpis(): Observable<ConhecimentoKpis> { return this.http.get<ConhecimentoKpis>(`${this.api}/kpis`).pipe(catchError(this.erro)); }
  destaques(): Observable<Destaques> { return this.http.get<Destaques>(`${this.api}/destaques`).pipe(catchError(this.erro)); }
  abrir(id: string): Observable<ArtigoDetalhe> { return this.http.get<ArtigoDetalhe>(`${this.api}/artigos/${encodeURIComponent(id)}`).pipe(catchError(this.erro)); }
  avaliar(id: string, nota: number): Observable<void> {
    return this.http.post<void>(`${this.api}/artigos/${encodeURIComponent(id)}/avaliacao`, { nota }).pipe(catchError(this.erro));
  }
  criar(a: ArtigoEntrada): Observable<unknown> { return this.http.post(`${this.api}/artigos`, a).pipe(catchError(this.erro)); }
  atualizar(id: string, a: ArtigoEntrada): Observable<unknown> { return this.http.put(`${this.api}/artigos/${encodeURIComponent(id)}`, a).pipe(catchError(this.erro)); }
  remover(id: string): Observable<void> { return this.http.delete<void>(`${this.api}/artigos/${encodeURIComponent(id)}`).pipe(catchError(this.erro)); }
  perguntar(pergunta: string): Observable<RespostaIa> { return this.http.post<RespostaIa>(`${this.api}/perguntar`, { pergunta }).pipe(catchError(this.erro)); }
  rascunho(tema: string, tipo: string): Observable<RascunhoIa> { return this.http.post<RascunhoIa>(`${this.api}/ia/rascunho`, { tema, tipo }).pipe(catchError(this.erro)); }
}
