import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { RefOption } from '../referencias/referencias.types';
import { params, tratarErro } from '../http-erro';

export type StatusRelatorio = 'RASCUNHO' | 'AGUARDANDO_EMBARQUE' | 'EMBARCADO' | 'EM_TRANSITO' | 'ENTREGUE';
export const STATUS_RELATORIO_LABEL: Record<string, string> = {
  RASCUNHO: 'Rascunho', AGUARDANDO_EMBARQUE: 'Aguardando Embarque', EMBARCADO: 'Embarcado', EM_TRANSITO: 'Em Trânsito', ENTREGUE: 'Entregue',
};
export interface LinhaRelatorio {
  id: string; referencia: string; cliente: string | null; paisCodigo: string | null; pais: string | null; produto: string | null;
  quantidade: number | null; unidade: string | null; valor: number | null; moeda: string | null; incoterm: string | null;
  porto: string | null; dataEmbarque: string | null; status: StatusRelatorio; margemPct: number | null; due: string | null;
}
export interface FatiaRelatorio { nome: string; valorUsd: number; percentual: number; }
export interface ResumoRelatorio {
  totalExportacoes: number; valorTotalUsd: number; margemMedia: number | null; topPais: string | null; topProduto: string | null;
  volumeToneladas: number; exportacoesMes: number; crescimentoPct: number | null; outrasMoedas: number;
  porPais: FatiaRelatorio[]; porProduto: FatiaRelatorio[];
}
export interface FiltroRelatorio { dataInicio?: string | null; dataFim?: string | null; pais?: string; produtoId?: string; clienteId?: string; status?: string; q?: string; }

/** Cliente real de /bff/relatorios/exportacoes. Sem mock. */
@Injectable({ providedIn: 'root' })
export class RelatorioExportacoesHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/relatorios/exportacoes`;
  private readonly erro = tratarErro('Relatórios');

  listar(f: FiltroRelatorio): Observable<LinhaRelatorio[]> { return this.http.get<LinhaRelatorio[]>(this.api, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  resumo(f: FiltroRelatorio): Observable<ResumoRelatorio> { return this.http.get<ResumoRelatorio>(`${this.api}/resumo`, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  opcoes(): Observable<{ paises: { value: string; nome: string }[]; produtos: { value: string; nome: string }[]; clientes: { value: string; nome: string }[] }> {
    return this.http.get<{ paises: RefOption[]; produtos: RefOption[]; clientes: RefOption[] }>(`${this.api}/opcoes`).pipe(catchError(this.erro));
  }
  arquivo(tipo: 'pdf' | 'xlsx' | 'csv', f: FiltroRelatorio): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.${tipo}`, { params: params({ ...f }), responseType: 'blob' }).pipe(catchError(this.erro));
  }
}
