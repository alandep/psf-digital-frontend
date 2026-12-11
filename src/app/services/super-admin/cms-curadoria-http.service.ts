import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';

export interface CmsItem {
  id: string; type: string; title: string; summary: string | null; content: string | null; sourceName: string | null;
  sourceUrl: string | null; country: string | null; sector: string | null; commodity: string | null; impactLevel: string | null;
  aiGenerated: boolean; aiAnalysis: string | null; reviewStatus: string; publicationStatus: string; publishedAt: string | null;
  scheduledAt: string | null; createdAt: string | null; updatedAt: string | null;
}
export interface CmsContagens {
  coletados: number; agrupados: number; analisados: number; publicados: number; aguardandoRevisao: number; agendados: number;
}

/** Cliente real da curadoria do CMS Intelligence (/bff/cms/intelligence). Sem mock. */
@Injectable({ providedIn: 'root' })
export class CmsCuradoriaHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/cms/intelligence`;
  private readonly erro = tratarErro('CMS Intelligence', 'Conteúdo não encontrado.');

  painel(): Observable<{ contagens: CmsContagens; itens: CmsItem[] }> {
    return this.http.get<{ contagens: CmsContagens; itens: CmsItem[] }>(`${this.api}/curadoria`).pipe(catchError(this.erro));
  }
  aprovar(id: string): Observable<unknown> { return this.http.post(`${this.api}/${id}/aprovar`, {}).pipe(catchError(this.erro)); }
  rejeitar(id: string): Observable<unknown> { return this.http.post(`${this.api}/curadoria/${id}/rejeitar`, {}).pipe(catchError(this.erro)); }
  publicar(id: string): Observable<unknown> { return this.http.post(`${this.api}/${id}/publicar`, {}).pipe(catchError(this.erro)); }
  arquivar(id: string): Observable<unknown> { return this.http.post(`${this.api}/${id}/arquivar`, {}).pipe(catchError(this.erro)); }
  agendar(id: string, quando: string): Observable<unknown> {
    return this.http.post(`${this.api}/curadoria/${id}/agendar`, { quando }).pipe(catchError(this.erro));
  }
  analisarIa(id: string): Observable<{ item: CmsItem; origem: 'IA' | 'LOCAL'; aviso: string }> {
    return this.http.post<{ item: CmsItem; origem: 'IA' | 'LOCAL'; aviso: string }>(`${this.api}/curadoria/${id}/analisar-ia`, {})
      .pipe(catchError(this.erro));
  }
}
