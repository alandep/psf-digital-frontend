import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, catchError, map, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  NavioDetalhe,
  NavioEmbarqueVinculado,
  NavioEntrada,
  NavioEscala,
  NavioFiltro,
  NavioIa,
  NavioKpis,
  NavioPagina,
} from '../../../types/navios';
import { ReferenciasHttpService } from '../referencias/referencias-http.service';
import { RefOption } from '../referencias/referencias.types';
import { TransportadorasHttpService } from './transportadoras-http.service';

type ErroNormalizado = Error & { code?: string; correlationId?: string; status?: number };

/** Item de GET /bff/logistica/navios/opcoes. */
export interface NavioOpcao { id: string; name: string; imo?: string | null; }

/** Mensagem pt-BR com o correlationId (quando existir). O errorInterceptor já normaliza o erro HTTP. */
export function mensagemErroNavio(err: unknown): string {
  const e = err as Partial<ErroNormalizado> | null;
  let base: string;
  switch (e?.status) {
    case 0: base = 'Sem conexão com o servidor. Verifique sua rede e tente novamente.'; break;
    case 403: base = 'Você não tem permissão para esta ação em Navios.'; break;
    case 404: base = 'Navio não encontrado.'; break;
    default: base = e?.message || 'Ocorreu um erro inesperado.';
  }
  return e?.correlationId && !base.includes(e.correlationId)
    ? `${base} (código de correlação: ${e.correlationId})`
    : base;
}

/** Cliente HTTP real de /bff/logistica/navios (contrato: docs/navios-contract.md). */
@Injectable({ providedIn: 'root' })
export class NaviosHttpService {
  private readonly http = inject(HttpClient);
  private readonly referencias = inject(ReferenciasHttpService);
  private readonly transportadoras = inject(TransportadorasHttpService);
  private readonly api = `${environment.bffBaseUrl}/bff/logistica/navios`;

  listar(filtro: NavioFiltro = {}, page = 0, size = 20): Observable<NavioPagina> {
    const params = this.params(filtro).set('page', String(page)).set('size', String(size));
    return this.http.get<NavioPagina>(this.api, { params }).pipe(catchError((e) => this.falha(e)));
  }

  kpis(filtro: NavioFiltro = {}): Observable<NavioKpis> {
    return this.http.get<NavioKpis>(`${this.api}/kpis`, { params: this.params(filtro) })
      .pipe(catchError((e) => this.falha(e)));
  }

  opcoes(): Observable<NavioOpcao[]> {
    return this.http.get<NavioOpcao[]>(`${this.api}/opcoes`).pipe(catchError((e) => this.falha(e)));
  }

  obter(id: string): Observable<NavioDetalhe> {
    return this.http.get<NavioDetalhe>(this.url(id)).pipe(catchError((e) => this.falha(e)));
  }

  escalas(id: string, page = 0, size = 50): Observable<NavioEscala[]> {
    const params = new HttpParams().set('page', String(page)).set('size', String(size));
    return this.http.get<NavioEscala[]>(`${this.url(id)}/escalas`, { params }).pipe(catchError((e) => this.falha(e)));
  }

  embarques(id: string): Observable<NavioEmbarqueVinculado[]> {
    return this.http.get<NavioEmbarqueVinculado[]>(`${this.url(id)}/embarques`).pipe(catchError((e) => this.falha(e)));
  }

  /** Gera ou lê do cache o resumo de IA (falha da IA volta em `aiNotice`). */
  ia(id: string): Observable<NavioIa> {
    return this.http.get<NavioIa>(`${this.url(id)}/ia`).pipe(catchError((e) => this.falha(e)));
  }

  criar(req: NavioEntrada): Observable<NavioDetalhe> {
    return this.http.post<NavioDetalhe>(this.api, req).pipe(catchError((e) => this.falha(e)));
  }

  /** `req.version` é obrigatório (controle otimista). */
  atualizar(id: string, req: NavioEntrada): Observable<NavioDetalhe> {
    return this.http.put<NavioDetalhe>(this.url(id), req).pipe(catchError((e) => this.falha(e)));
  }

  relatorioCsv(filtro: NavioFiltro = {}): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.csv`, { params: this.params(filtro), responseType: 'blob' })
      .pipe(catchError((e) => this.falha(e)));
  }

  relatorioPdf(filtro: NavioFiltro = {}): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.pdf`, { params: this.params(filtro), responseType: 'blob' })
      .pipe(catchError((e) => this.falha(e)));
  }

  // --- Combos (Combo_Referencia): value = código ISO alpha-2 / id da transportadora ---

  paisesBandeira(): Observable<RefOption[]> {
    return this.referencias.paises().pipe(
      map((l) => l.filter((p) => !!p.codigo).map((p) => ({ value: p.codigo as string, nome: p.nome, codigo: p.codigo }))),
    );
  }

  operadores(): Observable<RefOption[]> {
    return this.transportadoras.opcoes().pipe(
      map((l) => (l ?? []).map((t) => ({ value: t.id, nome: t.nome, codigo: null }))),
    );
  }

  private url(id: string): string {
    return `${this.api}/${encodeURIComponent(id)}`;
  }

  private params(f: NavioFiltro): HttpParams {
    let p = new HttpParams();
    const set = (k: string, v: string | undefined) => {
      if (v !== undefined && v.trim() !== '') p = p.set(k, v.trim());
    };
    set('q', f.q);
    set('tipo', f.tipo);
    set('status', f.status);
    set('bandeira', f.bandeira);
    return p;
  }

  private falha(err: unknown): Observable<never> {
    const e = err as ErroNormalizado;
    if (e instanceof Error) {
      const n = new Error(mensagemErroNavio(e)) as ErroNormalizado;
      n.code = e.code;
      n.correlationId = e.correlationId;
      n.status = e.status;
      return throwError(() => n);
    }
    return throwError(() => err);
  }
}
