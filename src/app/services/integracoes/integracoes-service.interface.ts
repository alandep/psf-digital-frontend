import { Observable } from 'rxjs';
import {
  IntegrationStatusItem,
  MapaModelosResponse,
  ProviderPath,
  PtaxCotacao,
  SiscomexCredentialRequest,
  SiscomexCredentialView,
  SiscomexQueryResponse
} from './integracoes.types';

export interface IIntegracoesService {
  status(): Observable<IntegrationStatusItem[]>;
  atualizarStatus(): Observable<IntegrationStatusItem[]>;
  testar(provider: ProviderPath): Observable<IntegrationStatusItem>;
  credenciais(): Observable<SiscomexCredentialView>;
  salvarCredenciais(req: SiscomexCredentialRequest): Observable<SiscomexCredentialView>;
  removerCredenciais(): Observable<void>;
  consultarDue(numero: string): Observable<SiscomexQueryResponse>;
  consultarLpco(numero: string): Observable<SiscomexQueryResponse>;
  consultarModeloLpco(codigo: string): Observable<SiscomexQueryResponse>;
  mapaModelos(): Observable<MapaModelosResponse>;
  mapaLpco(numero: string): Observable<SiscomexQueryResponse>;
  ptaxMoedas(): Observable<unknown>;
  ptaxCotacao(moeda: string, data: string): Observable<PtaxCotacao>;
}
