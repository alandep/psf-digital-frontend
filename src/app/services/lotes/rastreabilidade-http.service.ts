import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';
import {
  AITraceInsights,
  NovoEventoRastreio,
  RastreabilidadeBusca,
  RastreabilidadeLote,
  RastreabilidadeMetrics,
  SupplyChainNode,
  TimelineEvent,
  TraceDocument
} from '../../../types/rastreabilidade';

/**
 * Rastreabilidade farm-to-port no backend real (BFF /bff/rastreabilidade, RBAC lotes/rastreabilidade). A cadeia é
 * derivada do lote, inspeções, embarque, container, navio, DU-E e documentos; etapas de campo são registradas à mão.
 */
@Injectable({ providedIn: 'root' })
export class RastreabilidadeHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/rastreabilidade`;
  private readonly erro = tratarErro('a rastreabilidade', 'Lote não encontrado.');

  getLotes(): Observable<RastreabilidadeLote[]> {
    return this.http.get<RastreabilidadeLote[]>(this.api).pipe(catchError(this.erro));
  }

  getLoteById(id: string): Observable<RastreabilidadeLote> {
    return this.http.get<RastreabilidadeLote>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro));
  }

  getMetrics(): Observable<RastreabilidadeMetrics> {
    return this.http.get<RastreabilidadeMetrics>(`${this.api}/metricas`).pipe(catchError(this.erro));
  }

  getTimeline(loteId: string): Observable<TimelineEvent[]> {
    return this.http.get<TimelineEvent[]>(`${this.api}/${encodeURIComponent(loteId)}/timeline`).pipe(catchError(this.erro));
  }

  registrarEvento(loteId: string, e: NovoEventoRastreio): Observable<TimelineEvent> {
    return this.http
      .post<TimelineEvent>(`${this.api}/${encodeURIComponent(loteId)}/eventos`, e)
      .pipe(catchError(this.erro));
  }

  getSupplyChainNodes(loteId: string): Observable<SupplyChainNode[]> {
    return this.http.get<SupplyChainNode[]>(`${this.api}/${encodeURIComponent(loteId)}/cadeia`).pipe(catchError(this.erro));
  }

  getDocuments(loteId: string): Observable<TraceDocument[]> {
    return this.http.get<TraceDocument[]>(`${this.api}/${encodeURIComponent(loteId)}/documentos`).pipe(catchError(this.erro));
  }

  getAIInsights(loteId: string): Observable<AITraceInsights> {
    return this.http.get<AITraceInsights>(`${this.api}/${encodeURIComponent(loteId)}/insights`).pipe(catchError(this.erro));
  }

  /** Pergunta em linguagem natural (Gemini interpreta; sem IA, busca local por termos). */
  searchByNaturalLanguage(pergunta: string): Observable<RastreabilidadeBusca> {
    return this.http.post<RastreabilidadeBusca>(`${this.api}/busca`, { pergunta }).pipe(catchError(this.erro));
  }

  relatorio(tipo: 'pdf' | 'xlsx', q?: string): Observable<Blob> {
    const params: Record<string, string> = q ? { q } : {};
    return this.http
      .get(`${this.api}/relatorio.${tipo}`, { params, responseType: 'blob' })
      .pipe(catchError(tratarErro('o relatório de rastreabilidade')));
  }
}
