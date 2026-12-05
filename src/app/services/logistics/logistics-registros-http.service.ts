import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { environment } from '../../../environments/environment';
import { TransportadoraOpcao } from '../../../types/transportadoras';

/** GET /bff/logistica/navios/opcoes (NavioView). */
export interface NavioRegistro { id: string; name: string; imo?: string | null; }
/** Combo de transportadoras, mapeado de GET /bff/logistica/transportadoras/opcoes (TransportadoraOpcao). */
export interface TransportadoraRegistro { id: string; name: string; tipo?: string | null; }

/** Leitura fina dos cadastros logísticos reais (navios e transportadoras). */
@Injectable({ providedIn: 'root' })
export class LogisticsRegistrosHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/logistica`;

  navios(): Observable<NavioRegistro[]> { return this.http.get<NavioRegistro[]>(`${this.api}/navios/opcoes`); }
  transportadoras(): Observable<TransportadoraRegistro[]> {
    return this.http.get<TransportadoraOpcao[]>(`${this.api}/transportadoras/opcoes`).pipe(
      map((lista) => lista.map((o) => ({ id: o.id, name: o.nome, tipo: null }))),
    );
  }
}
