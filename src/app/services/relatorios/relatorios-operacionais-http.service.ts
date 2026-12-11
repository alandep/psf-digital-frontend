import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { params, tratarErro } from '../http-erro';

export interface GrupoRentabilidade { nome: string; operacoes: number; receita: number; custo: number; lucro: number; margemPct: number | null; }
export interface ResumoRentabilidade {
  receitaTotal: number; custoTotal: number; lucroTotal: number; margemMedia: number | null; melhorProduto: string | null;
  melhorCliente: string | null; piorOperacao: string | null; piorMargem: number | null; acimaMeta: number; abaixoMeta: number;
  metaMargem: number; semCusto: number; outrasMoedas: number; porProduto: GrupoRentabilidade[]; porCliente: GrupoRentabilidade[];
}
export interface OperacaoRentabilidade {
  id: string; referencia: string; cliente: string | null; produto: string | null; pais: string | null; data: string | null;
  receita: number; custo: number; lucro: number; margemPct: number; acimaMeta: boolean;
}
export interface FiltroRentabilidade { dataInicio?: string | null; dataFim?: string | null; pais?: string; produtoId?: string; clienteId?: string; q?: string; }

export interface GrupoLogistico { nome: string; embarques: number; otif: number | null; transitMedio: number | null; containers: number; custoPorContainer: number | null; }
export interface ResumoLogistico {
  totalEmbarques: number; otif: number | null; transitMedio: number | null; totalContainers: number; custoMedioContainer: number | null;
  atrasados: number; topArmador: string | null; topRota: string | null; porPorto: GrupoLogistico[]; porArmador: GrupoLogistico[]; outrasMoedas: number;
}
export interface EmbarqueRelatorio {
  id: string; referencia: string; navio: string | null; origem: string | null; destino: string | null; containers: number;
  partida: string | null; chegada: string | null; chegadaPrevista: boolean; transitDias: number | null; status: string;
  armador: string | null; custo: number | null; moeda: string; pontual: boolean | null; atrasoDias: number | null; atrasado: boolean;
}
export interface FiltroLogistico { dataInicio?: string | null; dataFim?: string | null; portoOrigem?: string; armador?: string; status?: string; q?: string; }

export type StatusRequisito = 'CONFORME' | 'PARCIAL' | 'NAO_CONFORME' | 'NAO_AVALIADO';
export const STATUS_REQ_LABEL: Record<string, string> = { CONFORME: 'Conforme', PARCIAL: 'Parcial', NAO_CONFORME: 'Não Conforme', NAO_AVALIADO: 'Não Avaliado' };
export const AREA_LABEL: Record<string, string> = {
  ADUANEIRO: 'Aduaneiro', FISCAL: 'Fiscal', SANITARIO: 'Sanitário', LICENCAS: 'Licenças', REGULATORIO: 'Regulatório',
  SANCOES: 'Sanções e Due Diligence', CAMBIAL: 'Cambial', AMBIENTAL: 'Ambiental',
};
export interface Requisito {
  codigo: string; area: string; requisito: string; baseLegal: string; status: StatusRequisito; conformidadePct: number | null;
  risco: number | null; detalhe: string; acoesPendentes: number; prazo: string | null; avaliadoEm: string; rota: string | null;
}
export interface AreaCompliance { area: string; conformes: number; parciais: number; naoConformes: number; naoAvaliados: number; pct: number | null; }
export interface ResumoCompliance {
  total: number; conformes: number; parciais: number; naoConformes: number; naoAvaliados: number; scoreGeral: number | null;
  riscosCriticos: number; acoesPendentes: number; porArea: AreaCompliance[];
}

/** Cliente real dos relatórios de Rentabilidade, Logístico e de Compliance. Sem mock. */
@Injectable({ providedIn: 'root' })
export class RelatoriosOperacionaisHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/relatorios`;
  private readonly erro = tratarErro('Relatórios');

  rentResumo(f: FiltroRentabilidade): Observable<ResumoRentabilidade> { return this.http.get<ResumoRentabilidade>(`${this.api}/rentabilidade/resumo`, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  rentOperacoes(f: FiltroRentabilidade): Observable<OperacaoRentabilidade[]> { return this.http.get<OperacaoRentabilidade[]>(`${this.api}/rentabilidade`, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  logResumo(f: FiltroLogistico): Observable<ResumoLogistico> { return this.http.get<ResumoLogistico>(`${this.api}/logistica/resumo`, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  logEmbarques(f: FiltroLogistico): Observable<EmbarqueRelatorio[]> { return this.http.get<EmbarqueRelatorio[]>(`${this.api}/logistica`, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  compResumo(): Observable<ResumoCompliance> { return this.http.get<ResumoCompliance>(`${this.api}/compliance/resumo`).pipe(catchError(this.erro)); }
  compRequisitos(f: { area?: string; status?: string; q?: string }): Observable<Requisito[]> {
    return this.http.get<Requisito[]>(`${this.api}/compliance`, { params: params({ ...f }) }).pipe(catchError(this.erro));
  }
  arquivo(relatorio: 'rentabilidade' | 'logistica' | 'compliance', tipo: 'pdf' | 'xlsx', f: Record<string, string | null | undefined>): Observable<Blob> {
    return this.http.get(`${this.api}/${relatorio}/relatorio.${tipo}`, { params: params(f), responseType: 'blob' }).pipe(catchError(this.erro));
  }
}
