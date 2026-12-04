import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Cidade } from '../../../types/localidade';
import {
  PortoCadastroRequest,
  PortoDetalhe,
  PortoEmbarques,
  PortoFiltros,
  PortoIndicadoresOperacionais,
  PortoInsights,
  PortoKpis,
  PortoLista,
  PortoRotaLogistica,
  PortoSimulacaoRequest,
  PortoSimulacaoResposta,
} from '../../../types/portos';
import { LocalidadeHttpService } from '../localidade/localidade-http.service';
import { ReferenciasHttpService } from '../referencias/referencias-http.service';
import { RefOption } from '../referencias/referencias.types';

/** Item de GET /bff/logistica/portos/opcoes (PortoView, combo de portos cadastrados). */
export interface PortoOpcao { id: string; name: string; unLocode?: string | null; }

/** Erro normalizado pelo errorInterceptor (mensagem pt-BR do backend + correlationId). */
export type PortoHttpError = Error & { code?: string; correlationId?: string; status?: number };

/**
 * Mensagem pt-BR para exibição, anexando o correlationId quando houver.
 * O errorInterceptor já converte HttpErrorResponse em Error com message/code/correlationId.
 */
export function portoErrorMessage(err: unknown, fallback = 'Não foi possível concluir a operação com Portos.'): string {
  const e = err as Partial<PortoHttpError> | null | undefined;
  const base = e?.message?.trim() || fallback;
  return e?.correlationId ? `${base} (código de correlação: ${e.correlationId})` : base;
}

/** Cliente real de /bff/logistica/portos (docs/portos-contract.md). */
@Injectable({ providedIn: 'root' })
export class PortosHttpService {
  private readonly http = inject(HttpClient);
  private readonly referencias = inject(ReferenciasHttpService);
  private readonly localidades = inject(LocalidadeHttpService);
  private readonly api = `${environment.bffBaseUrl}/bff/logistica/portos`;

  private params(f: PortoFiltros = {}, paginar = true): HttpParams {
    let p = new HttpParams();
    const set = (k: string, v: string | number | undefined | null) => {
      if (v !== undefined && v !== null && String(v).trim() !== '') p = p.set(k, String(v).trim());
    };
    set('q', f.q);
    set('country', f.country);
    set('portType', f.portType);
    set('operationalStatus', f.operationalStatus);
    set('congestionLevel', f.congestionLevel);
    if (paginar) {
      set('page', f.page);
      set('size', f.size);
    }
    return p;
  }

  listar(filtros: PortoFiltros = {}): Observable<PortoLista> {
    return this.http.get<PortoLista>(this.api, { params: this.params(filtros) });
  }

  kpis(filtros: PortoFiltros = {}): Observable<PortoKpis> {
    return this.http.get<PortoKpis>(`${this.api}/kpis`, { params: this.params(filtros, false) });
  }

  opcoes(): Observable<PortoOpcao[]> {
    return this.http.get<PortoOpcao[]>(`${this.api}/opcoes`);
  }

  obter(id: string): Observable<PortoDetalhe> {
    return this.http.get<PortoDetalhe>(`${this.api}/${encodeURIComponent(id)}`);
  }

  criar(req: PortoCadastroRequest): Observable<PortoDetalhe> {
    return this.http.post<PortoDetalhe>(this.api, req);
  }

  atualizar(id: string, req: PortoCadastroRequest): Observable<PortoDetalhe> {
    return this.http.put<PortoDetalhe>(`${this.api}/${encodeURIComponent(id)}`, req);
  }

  indicadores(id: string): Observable<PortoIndicadoresOperacionais> {
    return this.http.get<PortoIndicadoresOperacionais>(`${this.api}/${encodeURIComponent(id)}/indicadores`);
  }

  rotas(id: string): Observable<PortoRotaLogistica[]> {
    return this.http.get<PortoRotaLogistica[]>(`${this.api}/${encodeURIComponent(id)}/rotas`);
  }

  embarques(id: string): Observable<PortoEmbarques> {
    return this.http.get<PortoEmbarques>(`${this.api}/${encodeURIComponent(id)}/embarques`);
  }

  /** Score, alertas e ranking; resumo executivo só se já estiver em cache. */
  insights(id: string): Observable<PortoInsights> {
    return this.http.get<PortoInsights>(`${this.api}/${encodeURIComponent(id)}/insights`);
  }

  /** Gera o resumo executivo com IA (mede a franquia de IA do Tenant). */
  gerarInsights(id: string): Observable<PortoInsights> {
    return this.http.post<PortoInsights>(`${this.api}/${encodeURIComponent(id)}/insights`, null);
  }

  simular(req: PortoSimulacaoRequest): Observable<PortoSimulacaoResposta> {
    return this.http.post<PortoSimulacaoResposta>(`${this.api}/simulacao`, req);
  }

  /** PDF da lista com os mesmos filtros (sem paginação). */
  relatorioPdf(filtros: PortoFiltros = {}): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.pdf`, { params: this.params(filtros, false), responseType: 'blob' });
  }

  // --- Combos (Servico_Referencias / Localidade) ---

  paises(): Observable<RefOption[]> {
    return this.referencias.paises();
  }

  /** Portos de referência (value = UN/LOCODE; use o código para localizar o portoReferenciaId). */
  portosReferencia(pais?: string): Observable<RefOption[]> {
    return this.referencias.portos(undefined, pais);
  }

  /** Cidades brasileiras por UF (única fonte de cidades disponível). */
  cidades(uf: string): Observable<RefOption[]> {
    return this.localidades.listarCidades(uf).pipe(
      map((l: Cidade[]) => (l ?? []).map((c) => ({ value: c.name, nome: c.name, codigo: c.uf }))),
    );
  }

  produtos(): Observable<RefOption[]> { return this.referencias.produtos(); }
  incoterms(): Observable<RefOption[]> { return this.referencias.incoterms(); }
}
