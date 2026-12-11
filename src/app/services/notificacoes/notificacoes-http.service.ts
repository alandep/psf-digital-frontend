import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import { params, tratarErro } from '../http-erro';

export type Prioridade = 'CRITICA' | 'ALTA' | 'MEDIA' | 'BAIXA';
export type Canal = 'PLATAFORMA' | 'EMAIL' | 'PUSH' | 'WHATSAPP';
export const PRIORIDADE_LABEL: Record<string, string> = { CRITICA: 'Crítica', ALTA: 'Alta', MEDIA: 'Média', BAIXA: 'Baixa' };
export const CANAL_LABEL: Record<string, string> = { PLATAFORMA: 'Plataforma', EMAIL: 'E-mail', PUSH: 'Push', WHATSAPP: 'WhatsApp' };
export const CANAL_ICONE: Record<string, string> = { PLATAFORMA: 'computer', EMAIL: 'email', PUSH: 'notifications', WHATSAPP: 'chat' };
export const CATEGORIA_NOTIF_LABEL: Record<string, string> = {
  EXPORTACOES: 'Exportações', FINANCEIRO: 'Financeiro', VENDAS: 'Vendas', LOGISTICA: 'Logística', COMPLIANCE: 'Compliance',
  SUPPLY_CHAIN: 'Supply Chain', ESG: 'ESG', RELATORIOS: 'Relatórios', DOCUMENTOS: 'Documentos', QUALIDADE: 'Qualidade',
  CRM: 'CRM', SISTEMA: 'Sistema',
};

export interface Notificacao {
  id: string; tipo: string | null; titulo: string; mensagem: string | null; prioridade: Prioridade; categoria: string; canal: Canal;
  origem: string; link: string | null; lida: boolean; doUsuario: boolean; criadaEm: string;
}
export interface NotificacoesKpis { naoLidas: number; criticas: number; hoje: number; semana: number; }
export interface NotificacoesFiltro { q?: string; canal?: string; prioridade?: string; categoria?: string; status?: string; }

/** Cliente real de /bff/notificacoes. Mantém o contador de não lidas compartilhado com o sino do cabeçalho. */
@Injectable({ providedIn: 'root' })
export class NotificacoesHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/notificacoes`;
  private readonly erro = tratarErro('Notificações', 'Notificação não encontrada.');
  /** Não lidas do usuário atual (atualizado pelo sino e pela Central). */
  readonly naoLidas = signal(0);

  listar(f: NotificacoesFiltro): Observable<Notificacao[]> { return this.http.get<Notificacao[]>(this.api, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  kpis(): Observable<NotificacoesKpis> {
    return this.http.get<NotificacoesKpis>(`${this.api}/kpis`).pipe(tap((k) => this.naoLidas.set(k.naoLidas)), catchError(this.erro));
  }
  recentes(limite = 5): Observable<Notificacao[]> { return this.http.get<Notificacao[]>(`${this.api}/recentes`, { params: params({ limite }) }).pipe(catchError(this.erro)); }
  contarNaoLidas(): Observable<{ count: number }> {
    return this.http.get<{ count: number }>(`${this.api}/nao-lidas`).pipe(tap((c) => this.naoLidas.set(c.count)), catchError(this.erro));
  }
  marcar(id: string, lida: boolean): Observable<void> {
    return this.http.post<void>(`${this.api}/${encodeURIComponent(id)}/${lida ? 'lida' : 'nao-lida'}`, null).pipe(
      tap(() => this.naoLidas.set(Math.max(0, this.naoLidas() + (lida ? -1 : 1)))), catchError(this.erro));
  }
  marcarTodas(): Observable<{ marcadas: number }> {
    return this.http.post<{ marcadas: number }>(`${this.api}/lidas`, null).pipe(tap(() => this.naoLidas.set(0)), catchError(this.erro));
  }
}

/** "há 5 min", "há 3 h", "há 2 d" ou a data. */
export function tempoRelativo(iso: string): string {
  const d = new Date(iso).getTime();
  const s = Math.max(0, (Date.now() - d) / 1000);
  if (s < 60) return 'agora';
  if (s < 3600) return `${Math.floor(s / 60)} min`;
  if (s < 86400) return `${Math.floor(s / 3600)} h`;
  if (s < 7 * 86400) return `${Math.floor(s / 86400)} d`;
  return new Date(iso).toLocaleDateString('pt-BR');
}
