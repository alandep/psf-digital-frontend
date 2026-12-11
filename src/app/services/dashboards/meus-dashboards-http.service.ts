import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError, shareReplay, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  Dashboard, DashboardEntrada, DashboardsKpis, ExemploDashboard, MetricaCatalogo, RascunhoDashboard, WidgetDado,
  WidgetParametros,
} from '../../../types/dashboards';

type ErroNormalizado = Error & { status?: number; correlationId?: string; errors?: unknown };

export function mensagemErroDashboard(err: unknown): string {
  const e = err as Partial<ErroNormalizado> | null;
  switch (e?.status) {
    case 0: return 'Sem conexão com o servidor. Verifique sua rede e tente novamente.';
    case 403: return 'Você não tem permissão para esta ação em Dashboards.';
    case 404: return 'Dashboard não encontrado.';
    default: return e?.message || 'Ocorreu um erro inesperado.';
  }
}

/** Cliente real de /bff/bi (catálogo, meus dashboards, dados e gerador por IA). Sem mock. */
@Injectable({ providedIn: 'root' })
export class MeusDashboardsHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/bi`;
  private metricas$?: Observable<MetricaCatalogo[]>;
  private readonly erro = (e: unknown) => throwError(() => Object.assign(new Error(mensagemErroDashboard(e)), {
    status: (e as ErroNormalizado)?.status, errors: (e as ErroNormalizado)?.errors,
  }));

  metricas(): Observable<MetricaCatalogo[]> {
    if (!this.metricas$) {
      this.metricas$ = this.http.get<MetricaCatalogo[]>(`${this.api}/metricas`).pipe(shareReplay({ bufferSize: 1, refCount: false }));
    }
    return this.metricas$.pipe(catchError((e) => { this.metricas$ = undefined; return this.erro(e); }));
  }
  listar(): Observable<Dashboard[]> { return this.http.get<Dashboard[]>(`${this.api}/meus-dashboards`).pipe(catchError(this.erro)); }
  kpis(): Observable<DashboardsKpis> { return this.http.get<DashboardsKpis>(`${this.api}/meus-dashboards/kpis`).pipe(catchError(this.erro)); }
  obter(id: string): Observable<Dashboard> { return this.http.get<Dashboard>(`${this.api}/meus-dashboards/${encodeURIComponent(id)}`).pipe(catchError(this.erro)); }
  criar(req: DashboardEntrada): Observable<Dashboard> { return this.http.post<Dashboard>(`${this.api}/meus-dashboards`, req).pipe(catchError(this.erro)); }
  atualizar(id: string, req: DashboardEntrada): Observable<Dashboard> {
    return this.http.put<Dashboard>(`${this.api}/meus-dashboards/${encodeURIComponent(id)}`, req).pipe(catchError(this.erro));
  }
  duplicar(id: string): Observable<Dashboard> {
    return this.http.post<Dashboard>(`${this.api}/meus-dashboards/${encodeURIComponent(id)}/duplicar`, null).pipe(catchError(this.erro));
  }
  remover(id: string): Observable<void> { return this.http.delete<void>(`${this.api}/meus-dashboards/${encodeURIComponent(id)}`).pipe(catchError(this.erro)); }
  dados(id: string): Observable<WidgetDado[]> {
    return this.http.get<WidgetDado[]>(`${this.api}/meus-dashboards/${encodeURIComponent(id)}/dados`).pipe(catchError(this.erro));
  }
  preview(metricCode: string, parametros: WidgetParametros): Observable<WidgetDado> {
    return this.http.post<WidgetDado>(`${this.api}/metricas/preview`, { metricCode, parametros }).pipe(catchError(this.erro));
  }
  compartilhados(): Observable<Dashboard[]> { return this.http.get<Dashboard[]>(`${this.api}/dashboards-compartilhados`).pipe(catchError(this.erro)); }
  descompartilhar(id: string): Observable<void> {
    return this.http.post<void>(`${this.api}/meus-dashboards/${encodeURIComponent(id)}/descompartilhar`, null).pipe(catchError(this.erro));
  }
  csv(): Observable<Blob> { return this.http.get(`${this.api}/meus-dashboards/relatorio.csv`, { responseType: 'blob' }).pipe(catchError(this.erro)); }
  exemplos(): Observable<ExemploDashboard[]> { return this.http.get<ExemploDashboard[]>(`${this.api}/ia/dashboards/exemplos`).pipe(catchError(this.erro)); }
  gerar(prompt: string): Observable<RascunhoDashboard> {
    return this.http.post<RascunhoDashboard>(`${this.api}/ia/dashboards/gerar`, { prompt }).pipe(catchError(this.erro));
  }
}
