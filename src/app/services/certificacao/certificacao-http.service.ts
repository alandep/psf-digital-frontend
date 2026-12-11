import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { ICertificacaoService } from './certificacao-service.interface';
import { environment } from '../../../environments/environment';
import { CertificacaoApi, SalvarCertificacao } from '../../../types/certificacao-api';
import { AI_SERVICE } from '../ai/ai-service.token';
import { IAiService } from '../ai/ai-service.interface';
import { AiAnalyzeRequest } from '../../../types/ai-hub';

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
@Injectable({ providedIn: 'root' })
export class CertificacaoHttpService implements ICertificacaoService {
  private readonly http = inject(HttpClient);
  private readonly ai = inject<IAiService>(AI_SERVICE);
  private readonly api = `${environment.bffBaseUrl}/bff/compliance/certificacoes`;

  listar(status?: string): Observable<CertificacaoApi[]> {
    if (status) {
      const params = new HttpParams().set('status', status);
      return this.http.get<CertificacaoApi[]>(this.api, { params });
    }
    return this.http.get<CertificacaoApi[]>(this.api);
  }

  criar(payload: SalvarCertificacao): Observable<CertificacaoApi> {
    return this.http.post<CertificacaoApi>(this.api, payload);
  }

  atualizar(id: string, payload: SalvarCertificacao): Observable<CertificacaoApi> {
    return this.http.put<CertificacaoApi>(`${this.api}/${id}`, payload);
  }

  excluir(id: string): Observable<void> {
    return this.http.delete<void>(`${this.api}/${id}`);
  }

  verificarCompliance(input: string): Observable<string> {
    const req: AiAnalyzeRequest = { task: 'RISK_ANALYSIS', input };
    return this.ai.analisar(req).pipe(map(r => r.output));
  }
}
