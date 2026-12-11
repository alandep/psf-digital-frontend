import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError, of, shareReplay, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';

export type TipoConfig = 'BOOLEANO' | 'INTEIRO' | 'OPCAO' | 'INFO';
export interface ItemConfig {
  chave: string; rotulo: string; descricao: string; tipo: TipoConfig; valor: string; padrao: string; minimo: number | null;
  maximo: number | null; opcoes: string[]; aplicadoEm: string; rota: string | null; personalizado: boolean;
  alteradoEm: string | null; alteradoPor: string | null;
}
export interface CategoriaConfig { codigo: string; rotulo: string; descricao: string; icone: string; itens: ItemConfig[]; }

/** Cliente real de /bff/admin/configuracoes e /bff/configuracoes/efetivas. Sem mock. */
@Injectable({ providedIn: 'root' })
export class ConfiguracoesHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff`;
  private readonly erro = tratarErro('Configurações');
  private efetivas$?: Observable<Record<string, string>>;

  listar(): Observable<CategoriaConfig[]> { return this.http.get<CategoriaConfig[]>(`${this.api}/admin/configuracoes`).pipe(catchError(this.erro)); }
  salvar(valores: Record<string, string>): Observable<CategoriaConfig[]> {
    return this.http.put<CategoriaConfig[]>(`${this.api}/admin/configuracoes`, { valores }).pipe(tap(() => (this.efetivas$ = undefined)), catchError(this.erro));
  }
  restaurar(chave: string): Observable<CategoriaConfig[]> {
    return this.http.post<CategoriaConfig[]>(`${this.api}/admin/configuracoes/${encodeURIComponent(chave)}/restaurar`, null)
      .pipe(tap(() => (this.efetivas$ = undefined)), catchError(this.erro));
  }
  /** Valores que mudam o comportamento das telas; falha devolve vazio (as telas usam o padrão). */
  efetivas(): Observable<Record<string, string>> {
    this.efetivas$ ??= this.http.get<Record<string, string>>(`${this.api}/configuracoes/efetivas`).pipe(
      catchError(() => of({} as Record<string, string>)), shareReplay({ bufferSize: 1, refCount: false }));
    return this.efetivas$;
  }
}
