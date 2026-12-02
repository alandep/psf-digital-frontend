import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

/** GET /bff/logistica/navios (NavioView). */
export interface NavioRegistro { id: string; name: string; imo?: string | null; }
/** GET /bff/logistica/transportadoras (TransportadoraView). */
export interface TransportadoraRegistro { id: string; name: string; tipo?: string | null; }

/** Leitura fina dos cadastros logísticos reais (navios e transportadoras). */
@Injectable({ providedIn: 'root' })
export class LogisticsRegistrosHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/logistica`;

  navios(): Observable<NavioRegistro[]> { return this.http.get<NavioRegistro[]>(`${this.api}/navios`); }
  transportadoras(): Observable<TransportadoraRegistro[]> {
    return this.http.get<TransportadoraRegistro[]>(`${this.api}/transportadoras`);
  }
}
