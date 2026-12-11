import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { params, tratarErro } from '../http-erro';
import { ResultadoPreenchimentoIa } from '../../shared/components/preencher-com-ia/preencher-com-ia.component';

export type LeadStatus = 'NEW' | 'CONTACTED' | 'QUALIFIED' | 'TRIAL' | 'CUSTOMER' | 'LOST';
export interface SaasLead {
  id: string; nome: string; empresa: string | null; email: string; telefone: string | null; cnpj: string | null; canal: string;
  origem: string; campanha: string | null; mensagem: string | null; status: LeadStatus; motivoPerda: string | null; notas: string | null;
  organizationId: string | null; trialEm: string | null; clienteEm: string | null; criadoEm: string; atualizadoEm: string | null;
}
export interface LeadsKpis { total: number; novos: number; contatados: number; qualificados: number; emTrial: number; clientes: number; perdidos: number; }
export interface DadosLead {
  nome: string; empresa: string | null; email: string; telefone: string | null; cnpj: string | null; canal: string; origem: string | null;
  campanha?: string | null; mensagem?: string | null; notas?: string | null;
}
export interface ConversaoCanal {
  totalLeads: number; totalTrials: number; totalClientes: number; conversaoMedia: number; agrupamento: string; dias: number;
  analise: string | null; origemAnalise: 'IA' | 'LOCAL' | null;
  canais: { chave: string; rotulo: string; leads: number; trials: number; clientes: number; conversaoPct: number; conversaoTrialPct: number }[];
}

export const STATUS_LEAD: { valor: LeadStatus; rotulo: string; color: string; bg: string }[] = [
  { valor: 'NEW', rotulo: 'Novo', color: '#1565c0', bg: '#e3f2fd' },
  { valor: 'CONTACTED', rotulo: 'Contatado', color: '#5e35b1', bg: '#ede7f6' },
  { valor: 'QUALIFIED', rotulo: 'Qualificado', color: '#00838f', bg: '#e0f7fa' },
  { valor: 'TRIAL', rotulo: 'Em trial', color: '#ef6c00', bg: '#fff3e0' },
  { valor: 'CUSTOMER', rotulo: 'Cliente', color: '#2e7d32', bg: '#e8f5e9' },
  { valor: 'LOST', rotulo: 'Perdido', color: '#c62828', bg: '#ffebee' }
];
export const CANAIS_LEAD: { valor: string; rotulo: string }[] = [
  { valor: 'HOME', rotulo: 'Home' }, { valor: 'DEMO', rotulo: 'Demonstração' }, { valor: 'PRICING', rotulo: 'Preços' },
  { valor: 'INTELLIGENCE', rotulo: 'Intelligence' }, { valor: 'EVENT', rotulo: 'Evento' }, { valor: 'REFERRAL', rotulo: 'Indicação' },
  { valor: 'NEWSLETTER', rotulo: 'Newsletter' }, { valor: 'SIGNUP', rotulo: 'Cadastro no site' }, { valor: 'OUTRO', rotulo: 'Outro' }
];
const ORIGENS: Record<string, string> = {
  GOOGLE: 'Google', LINKEDIN: 'LinkedIn', REFERRAL: 'Indicação', DIRECT: 'Direto', NEWSLETTER: 'Newsletter', FACEBOOK: 'Facebook',
  INSTAGRAM: 'Instagram', YOUTUBE: 'YouTube'
};
export function rotuloOrigem(o: string | null): string {
  if (!o) { return 'Direto'; }
  if (ORIGENS[o]) { return ORIGENS[o]; }
  const s = o.replace(/_/g, ' ').toLowerCase();
  return s.charAt(0).toUpperCase() + s.slice(1);
}
export function rotuloCanal(c: string): string { return CANAIS_LEAD.find((x) => x.valor === c)?.rotulo ?? c; }

/** Cliente real de Leads (CRM do SaaS) e Conversão por Canal. Sem mock. */
@Injectable({ providedIn: 'root' })
export class SaasLeadsHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/super-admin`;
  private readonly erro = tratarErro('Leads', 'Lead não encontrado.');

  listar(f: { q?: string | null; status?: string | null; canal?: string | null; origem?: string | null }): Observable<SaasLead[]> {
    return this.http.get<SaasLead[]>(`${this.api}/leads`, { params: params(f) }).pipe(catchError(this.erro));
  }
  kpis(): Observable<LeadsKpis> { return this.http.get<LeadsKpis>(`${this.api}/leads/kpis`).pipe(catchError(this.erro)); }
  sincronizar(): Observable<LeadsKpis> { return this.http.post<LeadsKpis>(`${this.api}/leads/sincronizar`, {}).pipe(catchError(this.erro)); }
  salvar(id: string | null, d: DadosLead): Observable<SaasLead> {
    const r = id ? this.http.put<SaasLead>(`${this.api}/leads/${id}`, d) : this.http.post<SaasLead>(`${this.api}/leads`, d);
    return r.pipe(catchError(this.erro));
  }
  status(id: string, status: LeadStatus, motivo: string | null): Observable<SaasLead> {
    return this.http.patch<SaasLead>(`${this.api}/leads/${id}/status`, { status, motivo }).pipe(catchError(this.erro));
  }
  porTexto(texto: string): Observable<ResultadoPreenchimentoIa> {
    return this.http.post<ResultadoPreenchimentoIa>(`${this.api}/leads/ia/texto`, { texto }).pipe(catchError(this.erro));
  }
  porDocumento(file: File): Observable<ResultadoPreenchimentoIa> {
    const fd = new FormData();
    fd.append('file', file, file.name);
    return this.http.post<ResultadoPreenchimentoIa>(`${this.api}/leads/ia/documento`, fd).pipe(catchError(this.erro));
  }
  relatorio(tipo: 'csv' | 'xlsx', f: Record<string, string | null>): Observable<Blob> {
    return this.http.get(`${this.api}/leads/relatorio.${tipo}`, { params: params(f), responseType: 'blob' }).pipe(catchError(this.erro));
  }
  conversao(dias: number, agrupamento: string): Observable<ConversaoCanal> {
    return this.http.get<ConversaoCanal>(`${this.api}/conversao`, { params: params({ dias, agrupamento }) }).pipe(catchError(this.erro));
  }
}
