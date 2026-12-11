import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, catchError, shareReplay, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';

export type Gatilho = 'AGENDAMENTO' | 'EVENTO' | 'CONDICAO' | 'WEBHOOK';
export type Frequencia = 'DIARIA' | 'SEMANAL' | 'HORAS' | 'MINUTOS';
export type TipoAcao = 'NOTIFICAR' | 'EMAIL' | 'WEBHOOK';
export type StatusRegra = 'ATIVA' | 'PAUSADA' | 'ERRO';

export interface ParametroFato { chave: string; rotulo: string; minimo: number; maximo: number; padrao: number; }
export interface Fato { codigo: string; rotulo: string; descricao: string; categoria: string; expressao: string; parametros: ParametroFato[]; }
export interface Catalogo { fatos: Fato[]; categorias: string[]; prioridades: string[]; }
export interface ConfigGatilho { tipo: Gatilho; frequencia?: Frequencia | null; hora?: string | null; diaSemana?: number | null; intervalo?: number | null; }
export interface Condicao { fato: string; parametros: Record<string, number>; }
export interface Acao { tipo: TipoAcao; titulo?: string | null; mensagem?: string | null; destinatarios: string[]; url?: string | null; }
export interface RegraEntrada {
  nome: string; descricao?: string | null; categoria: string; prioridade: string; gatilho: ConfigGatilho; condicao: Condicao;
  acoes: Acao[]; ativa?: boolean; version?: number | null;
}
export interface Regra {
  id: string; nome: string; descricao?: string | null; categoria: string; prioridade: string; status: StatusRegra;
  gatilho: ConfigGatilho; condicao: Condicao; acoes: Acao[]; gatilhoTexto: string; condicaoTexto: string; acoesTexto: string;
  ultimaExecucao?: string | null; proximaExecucao?: string | null; totalExecucoes: number; taxaSucesso: number | null;
  falhasConsecutivas: number; webhookConfigurado: boolean; version: number; criadoPorNome?: string | null; createdAt: string;
}
export interface RegraSalva { regra: Regra; webhookToken?: string | null; webhookUrl?: string | null; }
export interface RegrasKpis { total: number; ativas: number; pausadas: number; comErro: number; execucoesHoje: number; taxaSucessoMedia: number | null; }
export interface Execucao {
  id: string; regraId: string; regraNome: string; categoria: string; gatilho: string; origem: string; status: string;
  iniciadoEm: string; duracaoMs: number; entidades: number; resultado?: string | null; erro?: string | null;
}
export interface PaginaExecucoes { items: Execucao[]; total: number; page: number; size: number; }
export interface HistoricoKpis { total: number; hoje: number; sucessos: number; falhas: number; tempoMedioMs: number | null; taxaSucesso: number | null; }
export interface Alvo { chave: string; rotulo: string; detalhe?: string | null; }
export interface ResultadoExecucao { status: string; entidades: number; resumo?: string | null; erro?: string | null; alvos: Alvo[]; }
export interface ExemploRegra { id: string; titulo: string; prompt: string; regra: RegraEntrada; }
export interface RascunhoRegra { regra: RegraEntrada; origem: 'IA' | 'MODELO'; avisos: string[]; }

export const CATEGORIA_LABEL: Record<string, string> = {
  DOCUMENTOS: 'Documentos', FINANCEIRO: 'Financeiro', COMPLIANCE: 'Compliance', LOGISTICA: 'Logística', QUALIDADE: 'Qualidade', EXPORTACOES: 'Exportações',
};
export const PRIORIDADE_LABEL: Record<string, string> = { BAIXA: 'Baixa', MEDIA: 'Média', ALTA: 'Alta', CRITICA: 'Crítica' };
export const GATILHO_LABEL: Record<Gatilho, string> = { AGENDAMENTO: 'Agendamento', EVENTO: 'Evento', CONDICAO: 'Condição', WEBHOOK: 'Webhook' };
export const STATUS_REGRA_LABEL: Record<StatusRegra, string> = { ATIVA: 'Ativa', PAUSADA: 'Pausada', ERRO: 'Com erro' };
export const STATUS_EXEC_LABEL: Record<string, string> = {
  SUCESSO: 'Sucesso', FALHA: 'Falha', PARCIAL: 'Parcial', TIMEOUT: 'Timeout', SEM_ALVOS: 'Sem casos',
};

type Erro = Error & { status?: number; errors?: unknown };

export function mensagemErroAutomacao(err: unknown): string {
  const e = err as Partial<Erro> | null;
  switch (e?.status) {
    case 0: return 'Sem conexão com o servidor. Verifique sua rede e tente novamente.';
    case 403: return 'Você não tem permissão para esta ação em Automação.';
    case 404: return 'Regra não encontrada.';
    default: return e?.message || 'Ocorreu um erro inesperado.';
  }
}

/** Cliente real de /bff/automacao. Sem mock. */
@Injectable({ providedIn: 'root' })
export class AutomacaoHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/automacao`;
  private catalogo$?: Observable<Catalogo>;
  private readonly erro = (e: unknown) => throwError(() => Object.assign(new Error(mensagemErroAutomacao(e)), {
    status: (e as Erro)?.status, errors: (e as Erro)?.errors,
  }));

  private p(o: Record<string, string | number | null | undefined>): HttpParams {
    let p = new HttpParams();
    for (const [k, v] of Object.entries(o)) if (v !== null && v !== undefined && String(v).trim() !== '') p = p.set(k, String(v));
    return p;
  }

  catalogo(): Observable<Catalogo> {
    if (!this.catalogo$) this.catalogo$ = this.http.get<Catalogo>(`${this.api}/catalogo`).pipe(shareReplay({ bufferSize: 1, refCount: false }));
    return this.catalogo$.pipe(catchError((e) => { this.catalogo$ = undefined; return this.erro(e); }));
  }
  regras(f: { q?: string; categoria?: string; gatilho?: string; status?: string } = {}): Observable<Regra[]> {
    return this.http.get<Regra[]>(`${this.api}/regras`, { params: this.p(f) }).pipe(catchError(this.erro));
  }
  kpis(): Observable<RegrasKpis> { return this.http.get<RegrasKpis>(`${this.api}/regras/kpis`).pipe(catchError(this.erro)); }
  obter(id: string): Observable<Regra> { return this.http.get<Regra>(`${this.api}/regras/${encodeURIComponent(id)}`).pipe(catchError(this.erro)); }
  criar(r: RegraEntrada): Observable<RegraSalva> { return this.http.post<RegraSalva>(`${this.api}/regras`, r).pipe(catchError(this.erro)); }
  atualizar(id: string, r: RegraEntrada): Observable<RegraSalva> {
    return this.http.put<RegraSalva>(`${this.api}/regras/${encodeURIComponent(id)}`, r).pipe(catchError(this.erro));
  }
  status(id: string, status: 'ATIVA' | 'PAUSADA'): Observable<Regra> {
    return this.http.post<Regra>(`${this.api}/regras/${encodeURIComponent(id)}/status`, { status }).pipe(catchError(this.erro));
  }
  executar(id: string): Observable<ResultadoExecucao> {
    return this.http.post<ResultadoExecucao>(`${this.api}/regras/${encodeURIComponent(id)}/executar`, null).pipe(catchError(this.erro));
  }
  novoToken(id: string): Observable<{ webhookToken: string; webhookUrl: string }> {
    return this.http.post<{ webhookToken: string; webhookUrl: string }>(`${this.api}/regras/${encodeURIComponent(id)}/webhook-token`, null).pipe(catchError(this.erro));
  }
  remover(id: string): Observable<void> { return this.http.delete<void>(`${this.api}/regras/${encodeURIComponent(id)}`).pipe(catchError(this.erro)); }
  simular(c: Condicao): Observable<Alvo[]> { return this.http.post<Alvo[]>(`${this.api}/simular`, c).pipe(catchError(this.erro)); }
  exemplos(): Observable<ExemploRegra[]> { return this.http.get<ExemploRegra[]>(`${this.api}/exemplos`).pipe(catchError(this.erro)); }
  gerar(prompt: string): Observable<RascunhoRegra> { return this.http.post<RascunhoRegra>(`${this.api}/ia/gerar`, { prompt }).pipe(catchError(this.erro)); }
  execucoes(f: { regraId?: string; status?: string; dias?: number | null }, page = 0, size = 20): Observable<PaginaExecucoes> {
    return this.http.get<PaginaExecucoes>(`${this.api}/execucoes`, { params: this.p({ ...f, page, size }) }).pipe(catchError(this.erro));
  }
  historicoKpis(dias?: number | null): Observable<HistoricoKpis> {
    return this.http.get<HistoricoKpis>(`${this.api}/execucoes/kpis`, { params: this.p({ dias }) }).pipe(catchError(this.erro));
  }
  csv(f: { regraId?: string; status?: string; dias?: number | null }): Observable<Blob> {
    return this.http.get(`${this.api}/execucoes.csv`, { params: this.p(f), responseType: 'blob' }).pipe(catchError(this.erro));
  }
  webhookBase(): string { return `${environment.bffBaseUrl}`; }
}
