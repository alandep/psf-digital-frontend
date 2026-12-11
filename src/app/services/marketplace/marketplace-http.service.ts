import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { params, tratarErro } from '../http-erro';

export type EstadoConector = 'ATIVO' | 'ERRO' | 'CONFIGURAR' | 'EM_BREVE';
export const ESTADO_LABEL: Record<string, string> = { ATIVO: 'Ativo', ERRO: 'Com erro', CONFIGURAR: 'Disponível', EM_BREVE: 'Em breve' };
export const CATEGORIA_CONECTOR_LABEL: Record<string, string> = {
  ERP: 'ERP', LOGISTICA: 'Logística', FINANCEIRO: 'Financeiro', COMPLIANCE: 'Compliance', ANALYTICS: 'Analytics', COMUNICACAO: 'Comunicação',
};

export interface Conector {
  codigo: string; nome: string; categoria: string; descricao: string; tipo: 'NATIVO' | 'PARCEIRO'; estado: EstadoConector;
  mensagem: string | null; testadoEm: string | null; exigeCredencial: boolean; rota: string | null; icone: string;
  lancadoEm: string | null; recursos: string[]; rating: number; avaliacoes: number; minhaNota: number | null; interesse: boolean;
  recomendado: boolean; motivoRecomendacao: string | null; novo: boolean;
}
export interface MarketplaceKpis { ativos: number; disponiveis: number; categorias: number; recentes: number; emBreve: number; }
export interface MarketplaceFiltro { q?: string; categoria?: string; estado?: string; ordem?: string; }

/** Cliente real de /bff/marketplace. Sem mock. */
@Injectable({ providedIn: 'root' })
export class MarketplaceHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/marketplace`;
  private readonly erro = tratarErro('Marketplace', 'Conector não encontrado.');

  conectores(f: MarketplaceFiltro): Observable<Conector[]> { return this.http.get<Conector[]>(`${this.api}/conectores`, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  kpis(): Observable<MarketplaceKpis> { return this.http.get<MarketplaceKpis>(`${this.api}/kpis`).pipe(catchError(this.erro)); }
  avaliar(codigo: string, nota: number): Observable<void> {
    return this.http.post<void>(`${this.api}/conectores/${encodeURIComponent(codigo)}/avaliacao`, { nota }).pipe(catchError(this.erro));
  }
  interesse(codigo: string, interesse: boolean): Observable<void> {
    return this.http.post<void>(`${this.api}/conectores/${encodeURIComponent(codigo)}/interesse`, { interesse }).pipe(catchError(this.erro));
  }
}
