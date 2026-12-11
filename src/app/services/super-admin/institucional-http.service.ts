import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';

export interface LinkOficial {
  id: string; categoria: string; nome: string; descricao: string | null; url: string; pais: string | null; ordem: number; ativo: boolean;
}
export interface DadosLink { categoria: string; nome: string; descricao: string | null; url: string; pais: string | null; }
export interface InstitucionalPainel { dados: Record<string, string>; links: LinkOficial[]; categorias: string[]; }

export const CATEGORIAS_LINK: Record<string, string> = {
  BRAZIL: 'Governo brasileiro', CUSTOMS: 'Aduana', PORTS: 'Portos', FOREIGN_TRADE: 'Comércio exterior', REGULATORY: 'Regulatório',
  INTERNATIONAL: 'Internacional', LOGISTICS: 'Logística', OTHER: 'Outros'
};

/** Cliente real do Conteúdo Institucional (/bff/cms/institucional). Sem mock. */
@Injectable({ providedIn: 'root' })
export class InstitucionalHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/cms/institucional`;
  private readonly erro = tratarErro('Conteúdo Institucional', 'Link não encontrado.');

  painel(): Observable<InstitucionalPainel> { return this.http.get<InstitucionalPainel>(this.api).pipe(catchError(this.erro)); }
  salvarDados(dados: Record<string, string>): Observable<Record<string, string>> {
    return this.http.put<Record<string, string>>(`${this.api}/dados`, { dados }).pipe(catchError(this.erro));
  }
  sugerirTextos(t: { mission: string; vision: string; values: string }):
      Observable<{ mission: string; vision: string; values: string; origem: string; aviso: string }> {
    return this.http.post<{ mission: string; vision: string; values: string; origem: string; aviso: string }>(`${this.api}/textos/ia`, t)
      .pipe(catchError(this.erro));
  }
  salvarLink(id: string | null, d: DadosLink): Observable<LinkOficial> {
    const r = id ? this.http.put<LinkOficial>(`${this.api}/links/${id}`, d) : this.http.post<LinkOficial>(`${this.api}/links`, d);
    return r.pipe(catchError(this.erro));
  }
  alternar(id: string): Observable<LinkOficial> { return this.http.post<LinkOficial>(`${this.api}/links/${id}/alternar`, {}).pipe(catchError(this.erro)); }
  mover(id: string, direcao: 'subir' | 'descer'): Observable<LinkOficial[]> {
    return this.http.post<LinkOficial[]>(`${this.api}/links/${id}/${direcao}`, {}).pipe(catchError(this.erro));
  }
  excluir(id: string): Observable<void> { return this.http.delete<void>(`${this.api}/links/${id}`).pipe(catchError(this.erro)); }
}
