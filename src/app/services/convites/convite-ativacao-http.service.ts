import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';

/** O que o convidado vê antes de ativar (sem observações internas). */
export interface ConvitePublico {
  nome: string; email: string; telefone: string | null; empresa: string; pais: string; cnpj: string | null;
  taxIdType: string | null; taxId: string | null; segmento: string | null; diasTeste: number; modulos: string[]; validoAte: string;
}
export interface DadosAtivacao {
  nome: string; telefone: string | null; senha: string; cpf: string | null; docTipo: string | null; docNumero: string | null;
  docPais: string | null; razaoSocial: string; nomeFantasia: string | null; segmento: string | null; paisEmpresa: string;
  cnpj: string | null; taxIdType: string | null; taxId: string | null; aceiteTermos: boolean; aceitePrivacidade: boolean;
}
export interface ConviteAtivado { email: string; trialFim: string; dadosDemo: boolean; }

/** Ativação pública do Convite de Experimentação (/bff/public/convites, sem sessão). */
@Injectable({ providedIn: 'root' })
export class ConviteAtivacaoHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/public/convites`;
  private readonly erro = tratarErro('Convite', 'Convite não encontrado.');

  consultar(token: string): Observable<ConvitePublico> {
    return this.http.get<ConvitePublico>(this.api, { params: { token } }).pipe(catchError(this.erro));
  }
  ativar(token: string, dados: DadosAtivacao): Observable<ConviteAtivado> {
    return this.http.post<ConviteAtivado>(`${this.api}/ativar`, { token, dados }).pipe(catchError(this.erro));
  }
}
