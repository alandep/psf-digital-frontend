import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ResultadoPreenchimentoIa } from '../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { RefOption } from '../referencias/referencias.types';
import { params, tratarErro } from '../http-erro';

export type StatusContato = 'ATIVO' | 'INATIVO';
export interface Contato {
  id: string; origem: 'CONTATO' | 'CLIENTE'; clienteId: string; clienteNome: string; clientePais?: string | null; nome: string;
  email?: string | null; telefone?: string | null; cargo?: string | null; departamento?: string | null; principal: boolean;
  status: StatusContato; observacoes?: string | null; version: number; atualizadoEm?: string | null;
}
export interface ContatoEntrada {
  clienteId: string; nome: string; email?: string | null; telefone?: string | null; cargo?: string | null;
  departamento?: string | null; principal?: boolean; status?: StatusContato; observacoes?: string | null; version?: number;
}
export interface ContatosFiltro { q?: string; status?: string; clienteId?: string; }
export interface ClienteOpcao extends RefOption { pais?: string | null; }

/** Cliente real de /bff/clientes/contatos. Sem mock. */
@Injectable({ providedIn: 'root' })
export class ContatosHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/clientes/contatos`;
  private readonly erro = tratarErro('Contatos', 'Contato não encontrado.');

  listar(f: ContatosFiltro): Observable<Contato[]> { return this.http.get<Contato[]>(this.api, { params: params({ ...f }) }).pipe(catchError(this.erro)); }
  clientes(): Observable<ClienteOpcao[]> { return this.http.get<ClienteOpcao[]>(`${this.api}/clientes`).pipe(catchError(this.erro)); }
  criar(c: ContatoEntrada): Observable<Contato> { return this.http.post<Contato>(this.api, c).pipe(catchError(this.erro)); }
  atualizar(id: string, c: ContatoEntrada): Observable<Contato> {
    return this.http.put<Contato>(`${this.api}/${encodeURIComponent(id)}`, c).pipe(catchError(this.erro));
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
  relatorio(tipo: 'csv' | 'pdf', f: ContatosFiltro): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.${tipo}`, { params: params({ ...f }), responseType: 'blob' }).pipe(catchError(this.erro));
  }
}
