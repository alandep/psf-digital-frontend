import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { params, tratarErro } from '../http-erro';

export type StatusConvite = 'RASCUNHO' | 'PENDENTE' | 'ATIVADO' | 'EXPIRADO' | 'REVOGADO' | 'CONVERTIDO';

export interface Convite {
  id: string; nome: string; email: string; telefone: string | null; empresa: string; pais: string; cnpj: string | null;
  taxIdType: string | null; taxId: string | null; segmento: string | null; diasTeste: number; modulos: string[];
  limiteIa: number | null; limiteOcr: number | null; dadosDemo: boolean; observacoes: string | null; status: StatusConvite;
  linkValidoAte: string | null; enviadoEm: string | null; envios: number; ativadoEm: string | null; trialFim: string | null;
  organizationId: string | null; leadId: string | null; revogadoEm: string | null; motivoRevogacao: string | null;
  convertidoEm: string | null; criadoEm: string; version: number;
}
export interface EventoConvite { id: string; tipo: string; detalhe: string | null; em: string; usuario: string | null; }
export interface UsoConvite {
  ultimoAcesso: string | null; acessos: number; eventosProduto: number; exportacoesCriadas: number; usosIa: number;
  paginasOcr: number; assinaturaStatus: string | null; trialFim: string | null; pagante: boolean;
}
export interface DetalheConvite { convite: Convite; eventos: EventoConvite[]; uso: UsoConvite | null; registrosDemo: number; }
export interface KpisConvites {
  total: number; rascunhos: number; pendentes: number; ativados: number; expirados: number; revogados: number; convertidos: number;
  taxaAtivacaoPct: number; taxaConversaoPct: number;
}
export interface OpcoesConvite { dias: number[]; modulos: Record<string, string>; status: string[]; }
export interface DadosConvite {
  nome: string; email: string; telefone: string | null; empresa: string; pais: string; cnpj: string | null;
  taxIdType: string | null; taxId: string | null; segmento: string | null; diasTeste: number; modulos: string[];
  limiteIa: number | null; limiteOcr: number | null; dadosDemo: boolean; observacoes: string | null;
}

export const STATUS_CONVITE: { valor: StatusConvite; rotulo: string; color: string; bg: string }[] = [
  { valor: 'RASCUNHO', rotulo: 'Rascunho', color: '#455a64', bg: '#eceff1' },
  { valor: 'PENDENTE', rotulo: 'Pendente', color: '#1565c0', bg: '#e3f2fd' },
  { valor: 'ATIVADO', rotulo: 'Ativado', color: '#ef6c00', bg: '#fff3e0' },
  { valor: 'EXPIRADO', rotulo: 'Expirado', color: '#6d4c41', bg: '#efebe9' },
  { valor: 'REVOGADO', rotulo: 'Revogado', color: '#c62828', bg: '#ffebee' },
  { valor: 'CONVERTIDO', rotulo: 'Convertido', color: '#2e7d32', bg: '#e8f5e9' }
];

export const DOCUMENTOS_FISCAIS = [
  { valor: 'VAT', rotulo: 'VAT (União Europeia)' }, { valor: 'NIF', rotulo: 'NIF (Portugal / Espanha)' },
  { valor: 'EIN', rotulo: 'EIN (Estados Unidos)' }, { valor: 'OUTRO', rotulo: 'Outro registro fiscal' }
];

export const ROTULOS_EVENTO: Record<string, string> = {
  CRIADO: 'Convite criado', EDITADO: 'Dados editados', ENVIADO: 'Convite enviado', REENVIADO: 'Convite reenviado',
  ATIVADO: 'Acesso ativado', PRORROGADO: 'Período prorrogado', REVOGADO: 'Convite revogado', DEMO_GERADO: 'Dados demonstrativos gerados',
  DEMO_REMOVIDO: 'Dados demonstrativos removidos', DEMO_FALHOU: 'Falha ao gerar dados demonstrativos', CONVERTIDO: 'Convertido em cliente'
};

/** Cliente real de /bff/super-admin/convites (Convites de Experimentação). Sem mock. */
@Injectable({ providedIn: 'root' })
export class ConvitesHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/super-admin/convites`;
  private readonly erro = tratarErro('Convites de Experimentação', 'Convite não encontrado.');

  opcoes(): Observable<OpcoesConvite> { return this.http.get<OpcoesConvite>(`${this.api}/opcoes`).pipe(catchError(this.erro)); }
  listar(q: string | null, status: string | null): Observable<Convite[]> {
    return this.http.get<Convite[]>(this.api, { params: params({ q, status }) }).pipe(catchError(this.erro));
  }
  kpis(): Observable<KpisConvites> { return this.http.get<KpisConvites>(`${this.api}/kpis`).pipe(catchError(this.erro)); }
  detalhe(id: string): Observable<DetalheConvite> { return this.http.get<DetalheConvite>(`${this.api}/${id}`).pipe(catchError(this.erro)); }
  criar(dados: DadosConvite, enviar: boolean): Observable<Convite> {
    return this.http.post<Convite>(this.api, { dados, enviar }).pipe(catchError(this.erro));
  }
  atualizar(id: string, dados: DadosConvite, version: number): Observable<Convite> {
    return this.http.put<Convite>(`${this.api}/${id}`, { dados, version }).pipe(catchError(this.erro));
  }
  enviar(id: string): Observable<Convite> { return this.http.post<Convite>(`${this.api}/${id}/enviar`, {}).pipe(catchError(this.erro)); }
  revogar(id: string, motivo: string): Observable<Convite> {
    return this.http.post<Convite>(`${this.api}/${id}/revogar`, { motivo }).pipe(catchError(this.erro));
  }
  prorrogar(id: string, dias: number): Observable<Convite> {
    return this.http.post<Convite>(`${this.api}/${id}/prorrogar`, { dias }).pipe(catchError(this.erro));
  }
  gerarDemo(id: string): Observable<{ registros: number }> {
    return this.http.post<{ registros: number }>(`${this.api}/${id}/dados-demo`, {}).pipe(catchError(this.erro));
  }
  removerDemo(id: string): Observable<{ registros: number }> {
    return this.http.delete<{ registros: number }>(`${this.api}/${id}/dados-demo`).pipe(catchError(this.erro));
  }
}
