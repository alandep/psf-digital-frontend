import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { INcmClassificacaoService } from './ncm-classificacao-service.interface';
import { environment } from '../../../environments/environment';
import { NcmClassificacaoApi, SalvarNcmClassificacao, NcmValidacaoResult } from '../../../types/ncm-classificacao-api';

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
@Injectable({ providedIn: 'root' })
export class NcmClassificacaoHttpService implements INcmClassificacaoService {
  private readonly http = inject(HttpClient);
  private readonly apiCrud = `${environment.bffBaseUrl}/bff/ncm-classificacoes`;
  private readonly apiValidar = `${environment.bffBaseUrl}/bff/ai/ncm/validar`;

  listar(): Observable<NcmClassificacaoApi[]> {
    return this.http.get<NcmClassificacaoApi[]>(this.apiCrud);
  }

  salvar(payload: SalvarNcmClassificacao): Observable<NcmClassificacaoApi> {
    return this.http.post<NcmClassificacaoApi>(this.apiCrud, payload);
  }

  validarNcm(ncmCode: string, productDescription?: string): Observable<NcmValidacaoResult> {
    return this.http.post<NcmValidacaoResult>(this.apiValidar, { ncmCode, productDescription });
  }
}
