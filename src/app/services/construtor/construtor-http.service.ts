import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, catchError, map, shareReplay, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { RefOption } from '../referencias/referencias.types';
import {
  ExemploTela, FonteReferencia, OpcaoReferencia, PaginaRegistros, RascunhoTela, RegistroTela, TelaEntrada, TelaGerada,
} from '../../../types/telas-geradas';

type Erro = Error & { status?: number; errors?: unknown; correlationId?: string };

export function mensagemErroConstrutor(err: unknown): string {
  const e = err as Partial<Erro> | null;
  switch (e?.status) {
    case 0: return 'Sem conexão com o servidor. Verifique sua rede e tente novamente.';
    case 403: return 'Você não tem permissão para esta ação no Construtor de Telas.';
    case 404: return 'Tela ou registro não encontrado.';
    default: return e?.message || 'Ocorreu um erro inesperado.';
  }
}

/** Cliente real de /bff/construtor. Sem mock. */
@Injectable({ providedIn: 'root' })
export class ConstrutorHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/construtor`;
  private readonly refs = new Map<FonteReferencia, Observable<RefOption[]>>();
  private readonly erro = (e: unknown) => throwError(() => Object.assign(new Error(mensagemErroConstrutor(e)), {
    status: (e as Erro)?.status, errors: (e as Erro)?.errors,
  }));

  exemplos(): Observable<ExemploTela[]> { return this.http.get<ExemploTela[]>(`${this.api}/exemplos`).pipe(catchError(this.erro)); }
  gerar(prompt: string): Observable<RascunhoTela> { return this.http.post<RascunhoTela>(`${this.api}/ia/gerar`, { prompt }).pipe(catchError(this.erro)); }
  listar(): Observable<TelaGerada[]> { return this.http.get<TelaGerada[]>(`${this.api}/telas`).pipe(catchError(this.erro)); }
  obter(id: string): Observable<TelaGerada> { return this.http.get<TelaGerada>(`${this.api}/telas/${encodeURIComponent(id)}`).pipe(catchError(this.erro)); }
  criar(req: TelaEntrada): Observable<TelaGerada> { return this.http.post<TelaGerada>(`${this.api}/telas`, req).pipe(catchError(this.erro)); }
  atualizar(id: string, req: TelaEntrada): Observable<TelaGerada> {
    return this.http.put<TelaGerada>(`${this.api}/telas/${encodeURIComponent(id)}`, req).pipe(catchError(this.erro));
  }
  remover(id: string): Observable<void> { return this.http.delete<void>(`${this.api}/telas/${encodeURIComponent(id)}`).pipe(catchError(this.erro)); }

  registros(id: string, q = '', page = 0, size = 20): Observable<PaginaRegistros> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (q.trim()) params = params.set('q', q.trim());
    return this.http.get<PaginaRegistros>(`${this.api}/telas/${encodeURIComponent(id)}/registros`, { params }).pipe(catchError(this.erro));
  }
  criarRegistro(id: string, dados: Record<string, unknown>): Observable<RegistroTela> {
    return this.http.post<RegistroTela>(`${this.api}/telas/${encodeURIComponent(id)}/registros`, { dados }).pipe(catchError(this.erro));
  }
  atualizarRegistro(id: string, registroId: string, dados: Record<string, unknown>, version: number): Observable<RegistroTela> {
    return this.http.put<RegistroTela>(`${this.api}/telas/${encodeURIComponent(id)}/registros/${encodeURIComponent(registroId)}`, { dados, version })
      .pipe(catchError(this.erro));
  }
  removerRegistro(id: string, registroId: string): Observable<void> {
    return this.http.delete<void>(`${this.api}/telas/${encodeURIComponent(id)}/registros/${encodeURIComponent(registroId)}`).pipe(catchError(this.erro));
  }
  csv(id: string): Observable<Blob> {
    return this.http.get(`${this.api}/telas/${encodeURIComponent(id)}/registros.csv`, { responseType: 'blob' }).pipe(catchError(this.erro));
  }

  /** Opções do cadastro do EIP para um combo (cache por fonte; falhas não ficam em cache). */
  referencias(fonte: FonteReferencia): Observable<RefOption[]> {
    let o = this.refs.get(fonte);
    if (!o) {
      o = this.http.get<OpcaoReferencia[]>(`${this.api}/referencias/${fonte}`).pipe(
        map((l) => (l ?? []).map((x) => ({ value: x.value, nome: x.nome, codigo: x.codigo ?? null }))),
        shareReplay({ bufferSize: 1, refCount: false }),
      );
      this.refs.set(fonte, o);
    }
    return o.pipe(catchError((e) => { this.refs.delete(fonte); return this.erro(e); }));
  }
}
