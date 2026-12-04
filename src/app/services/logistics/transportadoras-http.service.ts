import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, catchError, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  TransportadoraCadastrais,
  TransportadoraCadastroRequest,
  TransportadoraDetalhe,
  TransportadoraInsights,
  TransportadoraKpis,
  TransportadoraLista,
  TransportadoraListaParams,
  TransportadoraOpcao,
  TransportadoraSimulacaoRequest,
  TransportadoraSimulacaoResultado,
} from '../../../types/transportadoras';
import { Cidade, Estado } from '../../../types/localidade';
import { ReferenciasHttpService } from '../referencias/referencias-http.service';
import { RefOption } from '../referencias/referencias.types';
import { LocalidadeHttpService } from '../localidade/localidade-http.service';

type ErroNormalizado = Error & { code?: string; correlationId?: string; status?: number };

/** Remove tudo que não for dígito (CNPJ e telefone trafegam sem máscara). */
export function somenteDigitos(valor: string | null | undefined): string {
  return (valor ?? '').replace(/\D+/g, '');
}

/**
 * Mensagem de erro em pt-BR com o correlationId (quando existir) para suporte.
 * O errorInterceptor já normaliza HttpErrorResponse em Error com message/code/correlationId/status.
 */
export function mensagemErroTransportadora(err: unknown): string {
  const e = err as Partial<ErroNormalizado> | null;
  let base: string;
  switch (e?.status) {
    case 0: base = 'Sem conexão com o servidor. Verifique sua rede e tente novamente.'; break;
    case 403: base = 'Você não tem permissão para esta ação em Transportadoras.'; break;
    case 404: base = 'Transportadora não encontrada.'; break;
    default: base = e?.message || 'Ocorreu um erro inesperado.';
  }
  return e?.correlationId ? `${base} (código de correlação: ${e.correlationId})` : base;
}

/** Cliente HTTP real de /bff/logistica/transportadoras (contrato: docs/transportadoras-contract.md). */
@Injectable({ providedIn: 'root' })
export class TransportadorasHttpService {
  private readonly http = inject(HttpClient);
  private readonly referencias = inject(ReferenciasHttpService);
  private readonly localidade = inject(LocalidadeHttpService);
  private readonly api = `${environment.bffBaseUrl}/bff/logistica/transportadoras`;

  listar(filtros: TransportadoraListaParams = {}): Observable<TransportadoraLista> {
    return this.http
      .get<TransportadoraLista>(this.api, { params: this.params(filtros, true) })
      .pipe(catchError((e) => this.falha(e)));
  }

  kpis(filtros: TransportadoraListaParams = {}): Observable<TransportadoraKpis> {
    return this.http
      .get<TransportadoraKpis>(`${this.api}/kpis`, { params: this.params(filtros, false) })
      .pipe(catchError((e) => this.falha(e)));
  }

  opcoes(q?: string, somenteAtivas = false): Observable<TransportadoraOpcao[]> {
    let params = new HttpParams().set('somenteAtivas', String(somenteAtivas));
    if (q && q.trim()) params = params.set('q', q.trim());
    return this.http
      .get<TransportadoraOpcao[]>(`${this.api}/opcoes`, { params })
      .pipe(catchError((e) => this.falha(e)));
  }

  detalhe(id: string): Observable<TransportadoraDetalhe> {
    return this.http
      .get<TransportadoraDetalhe>(`${this.api}/${encodeURIComponent(id)}`)
      .pipe(catchError((e) => this.falha(e)));
  }

  criar(req: TransportadoraCadastroRequest): Observable<TransportadoraCadastrais> {
    return this.http
      .post<TransportadoraCadastrais>(this.api, this.semMascara(req))
      .pipe(catchError((e) => this.falha(e)));
  }

  /** `req.version` é obrigatório (controle otimista). */
  atualizar(id: string, req: TransportadoraCadastroRequest): Observable<TransportadoraCadastrais> {
    return this.http
      .put<TransportadoraCadastrais>(`${this.api}/${encodeURIComponent(id)}`, this.semMascara(req))
      .pipe(catchError((e) => this.falha(e)));
  }

  /** Último texto de IA em cache (ia = null quando não houver). */
  obterInsights(id: string): Observable<TransportadoraInsights> {
    return this.http
      .get<TransportadoraInsights>(`${this.api}/${encodeURIComponent(id)}/ia/insights`)
      .pipe(catchError((e) => this.falha(e)));
  }

  /** Gera o texto de IA (mede a franquia de IA). */
  gerarInsights(id: string): Observable<TransportadoraInsights> {
    return this.http
      .post<TransportadoraInsights>(`${this.api}/${encodeURIComponent(id)}/ia/insights`, {})
      .pipe(catchError((e) => this.falha(e)));
  }

  simular(req: TransportadoraSimulacaoRequest): Observable<TransportadoraSimulacaoResultado> {
    return this.http
      .post<TransportadoraSimulacaoResultado>(`${this.api}/simulacao`, req)
      .pipe(catchError((e) => this.falha(e)));
  }

  /** PDF da lista com os mesmos filtros (sem paginação). */
  relatorioPdf(filtros: TransportadoraListaParams = {}): Observable<Blob> {
    return this.http
      .get(`${this.api}/relatorio.pdf`, { params: this.params(filtros, false), responseType: 'blob' })
      .pipe(catchError((e) => this.falha(e)));
  }

  // Combos de localização (Combo_Referencia)
  paises(): Observable<RefOption[]> { return this.referencias.paises(); }
  estados(): Observable<Estado[]> { return this.localidade.listarEstados(); }
  cidades(uf: string): Observable<Cidade[]> { return this.localidade.listarCidades(uf); }

  private params(f: TransportadoraListaParams, paginar: boolean): HttpParams {
    let p = new HttpParams();
    const set = (k: string, v: unknown) => {
      if (v !== undefined && v !== null && v !== '') p = p.set(k, String(v));
    };
    set('q', typeof f.q === 'string' ? f.q.trim() : f.q);
    set('modalPrincipal', f.modalPrincipal);
    set('status', f.status);
    set('state', f.state);
    set('minScore', f.minScore);
    set('maxCostPerTon', f.maxCostPerTon);
    if (paginar) {
      set('page', f.page);
      set('size', f.size);
    }
    return p;
  }

  private semMascara(req: TransportadoraCadastroRequest): TransportadoraCadastroRequest {
    const body: TransportadoraCadastroRequest = { ...req, cnpj: somenteDigitos(req.cnpj) };
    if (req.phone != null) body.phone = somenteDigitos(req.phone);
    return body;
  }

  private falha(err: unknown): Observable<never> {
    const e = err as ErroNormalizado;
    if (e instanceof Error) {
      const normalizado = new Error(mensagemErroTransportadora(e)) as ErroNormalizado;
      normalizado.code = e.code;
      normalizado.correlationId = e.correlationId;
      normalizado.status = e.status;
      return throwError(() => normalizado);
    }
    return throwError(() => err);
  }
}
