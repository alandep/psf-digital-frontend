import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError, shareReplay } from 'rxjs';
import { environment } from '../../../environments/environment';
import { params, tratarErro } from '../http-erro';

export type Agregacao = 'CONTAGEM' | 'SOMA' | 'MEDIA' | 'MINIMO' | 'MAXIMO';
export const AGREGACAO_LABEL: Record<string, string> = { CONTAGEM: 'Contagem', SOMA: 'Soma', MEDIA: 'Média', MINIMO: 'Mínimo', MAXIMO: 'Máximo' };
export interface OpcaoCatalogo { codigo: string; rotulo: string; }
export interface DatasetExplorer { codigo: string; rotulo: string; descricao: string; campoData: string; dimensoes: OpcaoCatalogo[]; campos: OpcaoCatalogo[]; }
export interface ConsultaExplorer {
  dataset: string; dimensao: string; agregacao: Agregacao; campo: string | null; filtroDimensao: string | null; filtroValor: string | null;
  dataInicio: string | null; dataFim: string | null; limite: number | null;
}
export interface ConsultaRapida { id: string; titulo: string; descricao: string; icone: string; consulta: ConsultaExplorer; }
export interface CatalogoExplorer { datasets: DatasetExplorer[]; rapidas: ConsultaRapida[]; agregacoes: Agregacao[]; }
export interface ResultadoExplorer { consulta: ConsultaExplorer; descricao: string; total: number | null; itens: { rotulo: string; valor: number; percentual: number | null }[]; }
export interface PlanoExplorer { consulta: ConsultaExplorer; origem: 'IA' | 'LOCAL'; explicacao: string; avisos: string[]; }
export interface ConsultaSalva { id: string; name: string; dataset: string; queryJson: string; }

/** Cliente real de /bff/bi/explorer e /bff/bi/consultas. Sem mock. */
@Injectable({ providedIn: 'root' })
export class DataExplorerHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/bi`;
  private readonly erro = tratarErro('Data Explorer', 'Consulta não encontrada.');
  private catalogo$?: Observable<CatalogoExplorer>;

  catalogo(): Observable<CatalogoExplorer> {
    this.catalogo$ ??= this.http.get<CatalogoExplorer>(`${this.api}/explorer/catalogo`).pipe(shareReplay({ bufferSize: 1, refCount: false }));
    return this.catalogo$.pipe(catchError((e) => { this.catalogo$ = undefined; return this.erro(e); }));
  }
  valores(dataset: string, dimensao: string): Observable<string[]> {
    return this.http.get<string[]>(`${this.api}/explorer/valores`, { params: params({ dataset, dimensao }) }).pipe(catchError(this.erro));
  }
  executar(c: ConsultaExplorer): Observable<ResultadoExplorer> { return this.http.post<ResultadoExplorer>(`${this.api}/explorer/executar`, c).pipe(catchError(this.erro)); }
  planejar(pergunta: string): Observable<PlanoExplorer> { return this.http.post<PlanoExplorer>(`${this.api}/explorer/ia/planejar`, { pergunta }).pipe(catchError(this.erro)); }
  exportar(tipo: 'csv' | 'pdf' | 'xlsx', c: ConsultaExplorer): Observable<Blob> {
    return this.http.post(`${this.api}/explorer/exportar.${tipo}`, c, { responseType: 'blob' }).pipe(catchError(this.erro));
  }
  salvas(): Observable<ConsultaSalva[]> { return this.http.get<ConsultaSalva[]>(`${this.api}/consultas`).pipe(catchError(this.erro)); }
  salvar(nome: string, c: ConsultaExplorer): Observable<ConsultaSalva> {
    return this.http.post<ConsultaSalva>(`${this.api}/consultas`, { name: nome, dataset: c.dataset, queryJson: JSON.stringify(c) }).pipe(catchError(this.erro));
  }
  removerSalva(id: string): Observable<void> { return this.http.delete<void>(`${this.api}/consultas/${encodeURIComponent(id)}`).pipe(catchError(this.erro)); }
}
