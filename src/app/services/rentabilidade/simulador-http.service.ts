import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { catchError, map } from 'rxjs/operators';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';
import { SimulacaoHistorico, SimulacaoResult } from '../../../types/simulador-rentabilidade';
import { Cenario, CenarioComparison, CenariosMetrics } from '../../../types/rentabilidade-cenarios';
import { PRODUTO_SERVICE } from '../produto/produto-service.token';
import { RefOption } from '../referencias/referencias.types';

/** Custos informados em BRL; null = estimar pelo histórico de exportações do Tenant. */
export interface CustosInformados {
  produto: number | null;
  logistico: number | null;
  portuario: number | null;
  seguro: number | null;
  impostos: number | null;
  financeiro: number | null;
  comissoes: number | null;
}

export interface SimulacaoEntrada {
  productId: string;
  volume: number;
  unit: string;
  pricePerUnit: number;
  currency: string;
  incoterm: string;
  originPort: string;
  destinationCountry: string;
  exchangeRate: number | null;
  custos: CustosInformados;
  comissaoPct: number | null;
  financeiroPct: number | null;
}

export type SimulacaoResposta = SimulacaoResult & {
  id: string;
  cambio: number;
  fonteCambio: string;
  produtoNome: string;
  avisos: string[];
  breakdownItems: (SimulacaoResult['breakdownItems'][number] & { fonte: string })[];
};

export interface PainelCenarios extends CenariosMetrics {
  grupo?: string;
  comparacao: CenarioComparison[];
}

/** Simulador e Cenários de rentabilidade (BFF /bff/rentabilidade). */
@Injectable({ providedIn: 'root' })
export class SimuladorHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/rentabilidade`;
  private readonly produtos = inject(PRODUTO_SERVICE);
  private readonly erro = tratarErro('a rentabilidade', 'Registro não encontrado.');

  /** Produtos do catálogo com id (o simulador usa a alíquota de exportação e o histórico do produto). */
  opcoesProdutos(): Observable<RefOption[]> {
    return this.produtos.listar().pipe(map((l) => (l ?? []).map((p) => ({ value: p.id, nome: p.name ?? p.description ?? '', codigo: p.ncm ?? null }))));
  }

  simular(e: SimulacaoEntrada): Observable<SimulacaoResposta> {
    return this.http.post<SimulacaoResposta>(`${this.api}/simulacoes`, e).pipe(catchError(this.erro));
  }

  historico(): Observable<SimulacaoHistorico[]> {
    return this.http.get<SimulacaoHistorico[]>(`${this.api}/simulacoes`).pipe(catchError(this.erro));
  }

  analisar(id: string): Observable<{ texto: string; origem: string; aviso?: string }> {
    return this.http
      .post<{ texto: string; origem: string; aviso?: string }>(`${this.api}/simulacoes/${encodeURIComponent(id)}/analise`, {})
      .pipe(catchError(this.erro));
  }

  cenarios(): Observable<Cenario[]> {
    return this.http.get<Cenario[]>(`${this.api}/cenarios`).pipe(catchError(this.erro));
  }

  painelCenarios(): Observable<PainelCenarios> {
    return this.http.get<PainelCenarios>(`${this.api}/cenarios/painel`).pipe(catchError(this.erro));
  }

  salvarCenario(id: string | null, c: Partial<Cenario> & { productId: string }): Observable<Cenario> {
    return (id
      ? this.http.put<Cenario>(`${this.api}/cenarios/${encodeURIComponent(id)}`, c)
      : this.http.post<Cenario>(`${this.api}/cenarios`, c)
    ).pipe(catchError(this.erro));
  }

  excluirCenario(id: string): Observable<void> {
    return this.http.delete<void>(`${this.api}/cenarios/${encodeURIComponent(id)}`).pipe(catchError(this.erro));
  }
}
