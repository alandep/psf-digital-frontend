import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { params, tratarErro } from '../http-erro';

export const ACAO_AUDIT_LABEL: Record<string, string> = {
  CRIACAO: 'Criação', ATUALIZACAO: 'Atualização', EXCLUSAO: 'Exclusão', EXPORTACAO: 'Exportação', IMPORTACAO: 'Importação',
  APROVACAO: 'Aprovação', REJEICAO: 'Rejeição', ASSINATURA: 'Assinatura', EXECUCAO: 'Execução', IA: 'Uso de IA',
  SEGURANCA: 'Segurança', LOGIN: 'Login',
};
export const MODULO_AUDIT_LABEL: Record<string, string> = {
  CRM: 'CRM', SUPPLY_CHAIN: 'Supply Chain', ESG: 'ESG', COMPLIANCE: 'Compliance', LOGISTICA: 'Logística', FINANCEIRO: 'Financeiro',
  ANALYTICS: 'Analytics', RELATORIOS: 'Relatórios', AUTOMACAO: 'Automação', CONSTRUTOR: 'Construtor', ADMIN: 'Administração',
  INTEGRACOES: 'Integrações', DOCUMENTOS: 'Documentos', EXPORTACOES: 'Exportações', PRODUTOS: 'Produtos', CONHECIMENTO: 'Conhecimento',
  MARKETPLACE: 'Marketplace', IA: 'IA', COMMAND_CENTER: 'Command Center', USUARIOS: 'Usuários', SISTEMA: 'Sistema', SUPER_ADMIN: 'Super Admin',
};
export interface EventoAuditoria {
  id: string; origem: 'AUDITORIA' | 'SEGURANCA'; quando: string; usuarioId: string | null; usuarioNome: string | null;
  usuarioEmail: string | null; acao: string; acaoOriginal: string | null; modulo: string; entidade: string | null; entidadeId: string | null;
  descricao: string | null; metodo: string | null; caminho: string | null; status: number | null; ip: string | null; userAgent: string | null;
  duracaoMs: number | null; correlationId: string | null; critico: boolean;
}
export interface AuditoriaKpis { total: number; hoje: number; usuariosUnicos: number; criticas: number; moduloMaisAtivo: string | null; ultimoEvento: string | null; }
export interface FiltroAuditoria { q?: string; acao?: string; modulo?: string; usuarioId?: string; dataInicio?: string | null; dataFim?: string | null; critico?: string; }

/** Cliente real de /bff/admin/auditoria (somente leitura). Sem mock. */
@Injectable({ providedIn: 'root' })
export class AuditoriaHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/admin/auditoria`;
  private readonly erro = tratarErro('Auditoria');

  listar(f: FiltroAuditoria): Observable<EventoAuditoria[]> { return this.http.get<EventoAuditoria[]>(this.api, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  kpis(f: FiltroAuditoria): Observable<AuditoriaKpis> { return this.http.get<AuditoriaKpis>(`${this.api}/kpis`, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  usuarios(): Observable<{ id: string; nome: string; email: string }[]> { return this.http.get<{ id: string; nome: string; email: string }[]>(`${this.api}/usuarios`).pipe(catchError(this.erro)); }
  arquivo(tipo: 'csv' | 'xlsx' | 'pdf', f: FiltroAuditoria): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.${tipo}`, { params: params({ ...f }), responseType: 'blob' }).pipe(catchError(this.erro));
  }
}
