import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { params, tratarErro } from '../http-erro';

export type Situacao = 'NO_PRAZO' | 'EM_RISCO' | 'ATRASADO';
export const SITUACAO_LABEL: Record<Situacao, string> = { NO_PRAZO: 'No Prazo', EM_RISCO: 'Em Risco', ATRASADO: 'Atrasado' };
export const RISCO_LABEL: Record<string, string> = { BAIXO: 'Baixo', MEDIO: 'Médio', ALTO: 'Alto' };
export const MARCO_LABEL: Record<string, string> = {
  PEDIDO_CONFIRMADO: 'Pedido Confirmado', DOCUMENTACAO: 'Documentação', EMBARQUE: 'Embarque', TRANSITO: 'Trânsito',
  CHEGADA: 'Chegada', LIQUIDACAO_FINANCEIRA: 'Liquidação Financeira',
};

export interface OperacaoAtiva {
  exportId: string; referencia: string; cliente: string | null; produto: string | null; origemPorto: string | null; origemPais: string | null;
  destinoPorto: string | null; destinoPais: string | null; statusEmbarque: string | null; etd: string | null; eta: string | null;
  etaOriginal: string | null; valor: number | null; moeda: string | null; situacao: Situacao; risco: 'BAIXO' | 'MEDIO' | 'ALTO';
  motivos: string[]; docsPendentes: boolean; bloqueada: boolean;
}
export interface MetricasCommandCenter {
  operacoesAtivas: number; otif: number | null; receitaEmTransitoUsd: number; docsPendentes: number; alertasCompliance: number;
  cicloMedioDias: number | null; atrasadas: number; emRisco: number; semUsd: number;
}
export interface PainelCommandCenter { metricas: MetricasCommandCenter; operacoes: OperacaoAtiva[]; }
export interface MarcoTimeline { etapa: string; status: 'CONCLUIDO' | 'ATUAL' | 'PENDENTE'; data: string | null; prevista: boolean; }

/** Cliente real de /bff/command-center. Sem mock. */
@Injectable({ providedIn: 'root' })
export class CommandCenterHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/command-center`;
  private readonly erro = tratarErro('Command Center', 'Exportação não encontrada.');

  painel(q?: string, situacao?: string): Observable<PainelCommandCenter> {
    return this.http.get<PainelCommandCenter>(`${this.api}/painel`, { params: params({ q, situacao }) }).pipe(catchError(this.erro));
  }
  timeline(exportId: string): Observable<MarcoTimeline[]> {
    return this.http.get<MarcoTimeline[]>(`${this.api}/operacoes/${encodeURIComponent(exportId)}/timeline`).pipe(catchError(this.erro));
  }
  relatorio(tipo: 'csv' | 'pdf', q?: string, situacao?: string): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.${tipo}`, { params: params({ q, situacao }), responseType: 'blob' }).pipe(catchError(this.erro));
  }
}
