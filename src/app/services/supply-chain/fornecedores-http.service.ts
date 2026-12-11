import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ResultadoPreenchimentoIa } from '../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { params, tratarErro } from '../http-erro';

export type CategoriaFornecedor = 'MATERIA_PRIMA' | 'EMBALAGEM' | 'LOGISTICA' | 'EQUIPAMENTOS' | 'SERVICOS' | 'INSUMOS_AGRICOLAS' | 'OUTRO';
export type StatusFornecedor = 'PENDENTE' | 'QUALIFICADO' | 'CONDICIONAL' | 'REPROVADO' | 'BLOQUEADO';
export const CATEGORIA_FORNECEDOR_LABEL: Record<CategoriaFornecedor, string> = {
  MATERIA_PRIMA: 'Matéria-Prima', EMBALAGEM: 'Embalagem', LOGISTICA: 'Logística', EQUIPAMENTOS: 'Equipamentos',
  SERVICOS: 'Serviços', INSUMOS_AGRICOLAS: 'Insumos Agrícolas', OUTRO: 'Outro',
};
export const STATUS_FORNECEDOR_LABEL: Record<StatusFornecedor, string> = {
  PENDENTE: 'Pendente', QUALIFICADO: 'Qualificado', CONDICIONAL: 'Condicional', REPROVADO: 'Reprovado', BLOQUEADO: 'Bloqueado',
};

export interface Fornecedor {
  id: string; razaoSocial: string; nomeFantasia?: string | null; documento: string; paisCodigo: string; pais: string;
  cidade?: string | null; categoria: CategoriaFornecedor; status: StatusFornecedor; contatoNome?: string | null;
  email?: string | null; telefone?: string | null; website?: string | null; contratosAtivos: number; observacoes?: string | null;
  scoreRisco: number; altoRisco: boolean; performanceEntrega: number | null; ultimaAuditoria: string | null;
  ultimaNota: number | null; auditoriaVencida: boolean; riscoScreening: string | null; version: number;
}
export interface AvaliacaoFornecedor {
  id: string; dataAuditoria: string; nota: number; entregasTotal: number; entregasNoPrazo: number; observacoes?: string | null;
  usuarioNome?: string | null; criadaEm: string;
}
export interface FornecedorDetalhe { fornecedor: Fornecedor; avaliacoes: AvaliacaoFornecedor[]; }
export interface FornecedoresKpis {
  total: number; qualificados: number; pendentes: number; altoRisco: number; scoreMedioRisco: number | null; performanceEntrega: number | null;
}
export interface FornecedorEntrada {
  razaoSocial: string; nomeFantasia?: string | null; documento: string; pais: string; cidade?: string | null;
  categoria: CategoriaFornecedor; status: StatusFornecedor; contatoNome?: string | null; email?: string | null;
  telefone?: string | null; website?: string | null; contratosAtivos?: number; observacoes?: string | null; version?: number;
}
export interface NovaAvaliacao { dataAuditoria: string; nota: number; entregasTotal: number; entregasNoPrazo: number; observacoes?: string | null; }
export interface FornecedoresFiltro { q?: string; categoria?: string; status?: string; pais?: string; }

/** Cliente real de /bff/supply-chain/fornecedores. Sem mock. */
@Injectable({ providedIn: 'root' })
export class FornecedoresHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/supply-chain/fornecedores`;
  private readonly erro = tratarErro('Fornecedores', 'Fornecedor não encontrado.');

  listar(f: FornecedoresFiltro): Observable<Fornecedor[]> { return this.http.get<Fornecedor[]>(this.api, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  kpis(f: FornecedoresFiltro): Observable<FornecedoresKpis> { return this.http.get<FornecedoresKpis>(`${this.api}/kpis`, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  obter(id: string): Observable<FornecedorDetalhe> { return this.http.get<FornecedorDetalhe>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro)); }
  criar(f: FornecedorEntrada): Observable<FornecedorDetalhe> { return this.http.post<FornecedorDetalhe>(this.api, f).pipe(catchError(this.erro)); }
  atualizar(id: string, f: FornecedorEntrada): Observable<FornecedorDetalhe> {
    return this.http.put<FornecedorDetalhe>(`${this.api}/${encodeURIComponent(id)}`, f).pipe(catchError(this.erro));
  }
  avaliar(id: string, a: NovaAvaliacao): Observable<FornecedorDetalhe> {
    return this.http.post<FornecedorDetalhe>(`${this.api}/${encodeURIComponent(id)}/avaliacoes`, a).pipe(catchError(this.erro));
  }
  remover(id: string): Observable<void> { return this.http.delete<void>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro)); }
  porDocumento(file: File): Observable<ResultadoPreenchimentoIa> {
    const fd = new FormData();
    fd.append('file', file, file.name);
    return this.http.post<ResultadoPreenchimentoIa>(`${this.api}/ia/documento`, fd).pipe(catchError(this.erro));
  }
  porTexto(texto: string): Observable<ResultadoPreenchimentoIa> {
    return this.http.post<ResultadoPreenchimentoIa>(`${this.api}/ia/texto`, { texto }).pipe(catchError(this.erro));
  }
  relatorio(tipo: 'csv' | 'pdf', f: FornecedoresFiltro): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.${tipo}`, { params: params({ ...f }), responseType: 'blob' }).pipe(catchError(this.erro));
  }
}
