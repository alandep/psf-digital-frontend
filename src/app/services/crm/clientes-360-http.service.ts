import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, catchError, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ResultadoPreenchimentoIa } from '../../shared/components/preencher-com-ia/preencher-com-ia.component';

export type Segmento = 'AGRO' | 'TRADING' | 'INDUSTRIA' | 'VAREJO' | 'SERVICOS' | 'DISTRIBUIDOR' | 'OUTRO';
export type StatusCliente = 'ATIVO' | 'INATIVO' | 'PROSPECT';

export interface Cliente360 {
  id: string; razaoSocial: string; nomeFantasia?: string | null; documento?: string | null; paisCodigo?: string | null;
  pais?: string | null; cidade?: string | null; endereco?: string | null; segmento?: Segmento | null; contatoNome?: string | null;
  contatoEmail?: string | null; contatoTelefone?: string | null; website?: string | null; observacoes?: string | null;
  status: StatusCliente; receitaUsd: number; exportacoesAtivas: number; exportacoesTotal: number; recebimentosVencidos: number;
  riscoScreening?: string | null; scoreRisco: number | null; ultimaInteracao?: string | null; oportunidadesAbertas: number;
  pipelineUsd: number; version: number;
}
export interface Clientes360Kpis {
  totalClientes: number; receitaTotalUsd: number; exportacoesAtivas: number; scoreMedioRisco: number | null;
  oportunidadesAbertas: number; pipelineUsd: number;
}
export interface ClienteExportacao { id: string; referencia: string; status: string; valor: number | null; moeda: string | null; destino: string | null; criadaEm: string; }
export interface ClienteInteracao { id: string; tipo: string; descricao: string; ocorridoEm: string; usuarioNome?: string | null; }
export interface ClienteOportunidade { id: string; titulo: string; estagio: string; valor: number | null; moeda: string | null; probabilidade: number | null; fechamentoPrevisto: string | null; }
export interface Cliente360Detalhe { cliente: Cliente360; exportacoes: ClienteExportacao[]; interacoes: ClienteInteracao[]; oportunidades: ClienteOportunidade[]; }
export interface Cliente360Entrada {
  razaoSocial: string; nomeFantasia?: string | null; documento: string; pais: string; cidade?: string | null; endereco?: string | null;
  segmento?: Segmento | null; contatoNome?: string | null; contatoEmail?: string | null; contatoTelefone?: string | null;
  website?: string | null; observacoes?: string | null; status?: StatusCliente; version?: number;
}
export interface Clientes360Filtro { q?: string; pais?: string; segmento?: string; status?: string; }

export const SEGMENTO_LABEL: Record<Segmento, string> = {
  AGRO: 'Agro', TRADING: 'Trading', INDUSTRIA: 'Indústria', VAREJO: 'Varejo', SERVICOS: 'Serviços', DISTRIBUIDOR: 'Distribuidor', OUTRO: 'Outro',
};

type Erro = Error & { status?: number; errors?: unknown };

export function mensagemErroClientes(err: unknown): string {
  const e = err as Partial<Erro> | null;
  switch (e?.status) {
    case 0: return 'Sem conexão com o servidor. Verifique sua rede e tente novamente.';
    case 403: return 'Você não tem permissão para esta ação em Clientes.';
    case 404: return 'Cliente não encontrado.';
    default: return e?.message || 'Ocorreu um erro inesperado.';
  }
}

/** Cliente real de /bff/clientes-360 (mesmo cadastro de clientes das exportações). Sem mock. */
@Injectable({ providedIn: 'root' })
export class Clientes360HttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/clientes-360`;
  private readonly erro = (e: unknown) => throwError(() => Object.assign(new Error(mensagemErroClientes(e)), {
    status: (e as Erro)?.status, errors: (e as Erro)?.errors,
  }));

  private params(f: Clientes360Filtro): HttpParams {
    let p = new HttpParams();
    for (const [k, v] of Object.entries(f)) if (v && String(v).trim()) p = p.set(k, String(v).trim());
    return p;
  }

  listar(f: Clientes360Filtro): Observable<Cliente360[]> { return this.http.get<Cliente360[]>(this.api, { params: this.params(f) }).pipe(catchError(this.erro)); }
  kpis(f: Clientes360Filtro): Observable<Clientes360Kpis> { return this.http.get<Clientes360Kpis>(`${this.api}/kpis`, { params: this.params(f) }).pipe(catchError(this.erro)); }
  obter(id: string): Observable<Cliente360Detalhe> { return this.http.get<Cliente360Detalhe>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro)); }
  criar(req: Cliente360Entrada): Observable<Cliente360Detalhe> { return this.http.post<Cliente360Detalhe>(this.api, req).pipe(catchError(this.erro)); }
  atualizar(id: string, req: Cliente360Entrada): Observable<Cliente360Detalhe> {
    return this.http.put<Cliente360Detalhe>(`${this.api}/${encodeURIComponent(id)}`, req).pipe(catchError(this.erro));
  }
  interacao(id: string, tipo: string, descricao: string, ocorridoEm: string | null): Observable<Cliente360Detalhe> {
    return this.http.post<Cliente360Detalhe>(`${this.api}/${encodeURIComponent(id)}/interacoes`, { tipo, descricao, ocorridoEm }).pipe(catchError(this.erro));
  }
  preencherComIa(file: File): Observable<ResultadoPreenchimentoIa> {
    const fd = new FormData();
    fd.append('file', file, file.name);
    return this.http.post<ResultadoPreenchimentoIa>(`${this.api}/ocr`, fd).pipe(catchError(this.erro));
  }
  relatorio(tipo: 'csv' | 'pdf', f: Clientes360Filtro): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.${tipo}`, { params: this.params(f), responseType: 'blob' }).pipe(catchError(this.erro));
  }
}
