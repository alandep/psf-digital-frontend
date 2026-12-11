import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, forkJoin, of } from 'rxjs';
import { catchError, map } from 'rxjs/operators';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';
import { WatchlistItem, WatchlistSuggestion, WatchlistTargetType } from '../../../types/watchlist';
import { IntelligenceAlert } from '../../../types/intelligence-alert';
import { EXPORTACAO_SERVICE } from '../exportacao/exportacao-service.token';
import { ReferenciasHttpService } from '../referencias/referencias-http.service';

export const TARGET_TYPE_LABELS: Record<WatchlistTargetType, string> = {
  COUNTRY: 'País',
  PRODUCT: 'Produto',
  NCM: 'NCM',
  PORT: 'Porto',
  COMMODITY: 'Commodity',
  REGULATION: 'Tema regulatório',
  ROUTE: 'Rota'
};

/** Watchlist e alertas de inteligência do Tenant (BFF /bff/intelligence). */
@Injectable({ providedIn: 'root' })
export class WatchlistHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/intelligence`;
  private readonly exportacoes = inject(EXPORTACAO_SERVICE);
  private readonly referencias = inject(ReferenciasHttpService);
  private readonly erro = tratarErro('a inteligência de mercado');

  getWatchlist(): Observable<WatchlistItem[]> {
    return this.http.get<WatchlistItem[]>(`${this.api}/watchlist`).pipe(catchError(this.erro));
  }

  addItem(type: WatchlistTargetType, label: string): Observable<WatchlistItem> {
    return this.http.post<WatchlistItem>(`${this.api}/watchlist`, { type, label }).pipe(catchError(this.erro));
  }

  toggleItem(id: string): Observable<WatchlistItem> {
    return this.http.post<WatchlistItem>(`${this.api}/watchlist/${encodeURIComponent(id)}/toggle`, {}).pipe(catchError(this.erro));
  }

  removeItem(id: string): Observable<void> {
    return this.http.delete<void>(`${this.api}/watchlist/${encodeURIComponent(id)}`).pipe(catchError(this.erro));
  }

  getAlerts(): Observable<IntelligenceAlert[]> {
    return this.http.get<IntelligenceAlert[]>(`${this.api}/alertas`).pipe(catchError(this.erro));
  }

  markAlertRead(id: string): Observable<IntelligenceAlert> {
    return this.http.post<IntelligenceAlert>(`${this.api}/alertas/${encodeURIComponent(id)}/lida`, {}).pipe(catchError(this.erro));
  }

  /** Sugestões a partir da operação real: destinos e produtos das exportações do Tenant. */
  getSuggestions(atuais: WatchlistItem[]): Observable<WatchlistSuggestion[]> {
    const ja = new Set(atuais.map((i) => `${i.type}|${i.label.toLowerCase()}`));
    return this.exportacoes.getExportacoes().pipe(
      catchError(() => of([])),
      map((lista) => {
        const conta = new Map<string, { s: WatchlistSuggestion; n: number }>();
        const add = (type: WatchlistTargetType, label?: string | null) => {
          const l = (label ?? '').replace(/ \+\d+$/, '').trim();
          if (!l) return;
          const k = `${type}|${l.toLowerCase()}`;
          if (ja.has(k)) return;
          const atual = conta.get(k) ?? { s: { type, label: l }, n: 0 };
          atual.n++;
          conta.set(k, atual);
        };
        for (const e of lista) {
          if (e.export_status === 'Cancelled') continue;
          add('COUNTRY', e.destination_country);
          add('PRODUCT', e.product_name);
          add('NCM', e.ncm_code);
          add('PORT', e.port_destination);
        }
        return [...conta.values()].sort((a, b) => b.n - a.n).slice(0, 8).map((x) => x.s);
      })
    );
  }

  /** Opções de combo por tipo (dados que já existem no EIP). */
  opcoes(): Observable<Partial<Record<WatchlistTargetType, { value: string; nome: string; codigo?: string | null }[]>>> {
    const seguro = <T>(o: Observable<T[]>) => o.pipe(catchError(() => of([] as T[])));
    return forkJoin({
      COUNTRY: seguro(this.referencias.paises()),
      PORT: seguro(this.referencias.portos()),
      PRODUCT: seguro(this.referencias.produtos())
    }).pipe(
      map((r) => ({
        COUNTRY: r.COUNTRY.map((o) => ({ ...o, value: o.nome })),
        PORT: r.PORT.map((o) => ({ ...o, value: o.nome })),
        PRODUCT: r.PRODUCT.map((o) => ({ ...o, value: o.nome }))
      }))
    );
  }
}
