import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { params, tratarErro } from '../http-erro';

export interface SaasPainel {
  kpis: { mrr: number; arr: number; arpa: number; empresasAtivas: number; trials: number; inadimplentes: number; churnPct: number;
    cancelamentos30d: number };
  mrrPorPlano: { plano: string; mrr: number; empresas: number }[];
  alertas: { nivel: 'ERRO' | 'ATENCAO' | 'INFO'; icone: string; texto: string }[];
  analise: { texto: string; origem: 'IA' | 'LOCAL' };
  northStar: { valor: number; anterior: number; variacaoPct: number | null };
  funil: { chave: string; rotulo: string; valor: number; conversaoPct: number | null }[];
  saude: { mrr: number; arr: number; arpa: number; receitaBruta: number; taxasPagamento: number; impostos: number; iaOcrCloud: number;
    margemContribuicao: number; custosFixos: number; contribuicaoOperacional: number; clientes: number; breakEven: number | null;
    cotacaoUsd: number | null; cotacaoData: string | null; cotacaoFonte: string | null };
  unitEconomics: { orgId: string; empresa: string; assinatura: number; ia: number; ocr: number; storage: number; cloud: number;
    contribuicao: number; margemPct: number | null; score: 'GREEN' | 'YELLOW' | 'RED' | 'SEM_RECEITA' }[];
  empresas: { orgId: string; empresa: string; cnpj: string | null; plano: string | null; planCode: string | null; status: string;
    mrr: number; proximaCobranca: string | null; usuarios: number; gateway: boolean }[];
  parametrosPendentes: boolean;
  geradoEm: string;
}
export interface SaasParametro { chave: string; rotulo: string; valor: number; }
export interface SaasPlano { code: string; name: string; mensal: number; anual: number; }
export interface SaasAssinatura {
  status: string; planCode: string; planName: string; intervalo: string; valor: number; valorCobrado: number; inicioPeriodo: string | null;
  fimPeriodo: string | null; fimTrial: string | null; proximaCobranca: string | null; formaPagamento: string | null; cartao: string | null;
  gatewayVinculado: boolean; cancelarNoFimDoPeriodo: boolean; cupom: string | null; motivoSuspensao: string | null; suspensaEm: string | null;
  faturas: { numero: string | null; periodo: string | null; valor: number; valorLiquido: number | null; status: string; vencimento: string | null;
    pagaEm: string | null; formaPagamento: string | null; url: string | null }[];
}
export interface EventosResumo {
  total: number; maisFrequente: string | null; maisFrequenteRotulo: string | null; tenantsAtivos: number; primeirasExportacoes: number;
  porTipo: { evento: string; rotulo: string; total: number }[]; dias: number;
}
export interface EventoProduto {
  quando: string; orgId: string; empresa: string | null; evento: string; rotulo: string; detalhe: string; usuario: string | null;
}

/** Cliente real do Command Center e dos Eventos de Produto (Super Admin). Sem mock. */
@Injectable({ providedIn: 'root' })
export class SaasAdminHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/super-admin`;
  private readonly erro = tratarErro('Super Admin', 'Empresa não encontrada.');

  painel(atualizar = false): Observable<SaasPainel> {
    return this.http.get<SaasPainel>(`${this.api}/saas/painel`, { params: params({ atualizar }) }).pipe(catchError(this.erro));
  }
  parametros(): Observable<SaasParametro[]> {
    return this.http.get<SaasParametro[]>(`${this.api}/saas/parametros`).pipe(catchError(this.erro));
  }
  salvarParametros(valores: Record<string, number>): Observable<SaasParametro[]> {
    return this.http.put<SaasParametro[]>(`${this.api}/saas/parametros`, { valores }).pipe(catchError(this.erro));
  }
  planos(): Observable<SaasPlano[]> {
    return this.http.get<SaasPlano[]>(`${this.api}/saas/planos`).pipe(catchError(this.erro));
  }
  assinatura(orgId: string): Observable<SaasAssinatura> {
    return this.http.get<SaasAssinatura>(`${this.api}/saas/tenants/${orgId}/assinatura`).pipe(catchError(this.erro));
  }
  alterarPlano(orgId: string, planCode: string, intervalo: string | null): Observable<void> {
    return this.http.post<void>(`${this.api}/saas/tenants/${orgId}/plano`, { planCode, intervalo }).pipe(catchError(this.erro));
  }
  suspender(orgId: string, motivo: string): Observable<void> {
    return this.http.post<void>(`${this.api}/saas/tenants/${orgId}/suspender`, { motivo }).pipe(catchError(this.erro));
  }
  reativar(orgId: string): Observable<void> {
    return this.http.post<void>(`${this.api}/saas/tenants/${orgId}/reativar`, {}).pipe(catchError(this.erro));
  }
  eventosResumo(dias: number): Observable<EventosResumo> {
    return this.http.get<EventosResumo>(`${this.api}/eventos-produto/resumo`, { params: params({ dias }) }).pipe(catchError(this.erro));
  }
  eventos(dias: number, tipo: string | null, q: string | null): Observable<EventoProduto[]> {
    return this.http.get<EventoProduto[]>(`${this.api}/eventos-produto/fluxo`, { params: params({ dias, tipo, q }) })
      .pipe(catchError(this.erro));
  }
  tiposEvento(): Observable<{ evento: string; rotulo: string }[]> {
    return this.http.get<{ evento: string; rotulo: string }[]>(`${this.api}/eventos-produto/tipos`).pipe(catchError(this.erro));
  }
}
