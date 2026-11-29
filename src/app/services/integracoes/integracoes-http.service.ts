import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { IIntegracoesService } from './integracoes-service.interface';
import {
  IntegrationStatusItem,
  MapaModelosResponse,
  ProviderPath,
  PtaxCotacao,
  SiscomexCredentialRequest,
  SiscomexCredentialView,
  SiscomexQueryResponse
} from './integracoes.types';

/** Cliente do BFF /bff/integracoes (contrato docs/integrations-government.md). */
@Injectable({ providedIn: 'root' })
export class IntegracoesHttpService implements IIntegracoesService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/integracoes`;

  private seg(value: string): string {
    return encodeURIComponent(value.trim());
  }

  status(): Observable<IntegrationStatusItem[]> {
    return this.http.get<IntegrationStatusItem[]>(`${this.api}/status`);
  }

  atualizarStatus(): Observable<IntegrationStatusItem[]> {
    return this.http.post<IntegrationStatusItem[]>(`${this.api}/status/atualizar`, {});
  }

  testar(provider: ProviderPath): Observable<IntegrationStatusItem> {
    return this.http.post<IntegrationStatusItem>(`${this.api}/${provider}/testar`, {});
  }

  credenciais(): Observable<SiscomexCredentialView> {
    return this.http.get<SiscomexCredentialView>(`${this.api}/siscomex/credenciais`);
  }

  salvarCredenciais(req: SiscomexCredentialRequest): Observable<SiscomexCredentialView> {
    return this.http.put<SiscomexCredentialView>(`${this.api}/siscomex/credenciais`, req);
  }

  removerCredenciais(): Observable<void> {
    return this.http.delete<void>(`${this.api}/siscomex/credenciais`);
  }

  consultarDue(numero: string): Observable<SiscomexQueryResponse> {
    return this.http.get<SiscomexQueryResponse>(`${this.api}/siscomex/due/${this.seg(numero)}`);
  }

  consultarLpco(numero: string): Observable<SiscomexQueryResponse> {
    return this.http.get<SiscomexQueryResponse>(`${this.api}/siscomex/lpco/${this.seg(numero)}`);
  }

  consultarModeloLpco(codigo: string): Observable<SiscomexQueryResponse> {
    return this.http.get<SiscomexQueryResponse>(`${this.api}/siscomex/lpco/modelo/${this.seg(codigo)}`);
  }

  mapaModelos(): Observable<MapaModelosResponse> {
    return this.http.get<MapaModelosResponse>(`${this.api}/mapa/lpco/modelos`);
  }

  mapaLpco(numero: string): Observable<SiscomexQueryResponse> {
    return this.http.get<SiscomexQueryResponse>(`${this.api}/mapa/lpco/${this.seg(numero)}`);
  }

  ptaxMoedas(): Observable<unknown> {
    return this.http.get<unknown>(`${this.api}/bacen/ptax/moedas`);
  }

  ptaxCotacao(moeda: string, data: string): Observable<PtaxCotacao> {
    const params = new HttpParams().set('moeda', moeda).set('data', data);
    return this.http.get<PtaxCotacao>(`${this.api}/bacen/ptax/cotacao`, { params });
  }
}
