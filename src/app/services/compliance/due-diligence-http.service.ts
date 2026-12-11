import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, catchError, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  EntidadeCadastrada, NovaScreeningEntrada, ResolucaoEntrada, ScreeningArquivo, ScreeningDetalhe, ScreeningFiltro,
  ScreeningKpis, ScreeningPagina,
} from '../../../types/due-diligence';
import {
  Importacao, LayoutImportacao, ListaEntrada, ListaSancoes, NovaVerificacaoEntrada, SancoesFiltro, SancoesKpis,
  VerificacaoDetalhe, VerificacaoPagina, VerificacaoSancao,
} from '../../../types/sancoes';
import { IaResumo } from '../../../types/regulamentacoes';

type ErroNormalizado = Error & { code?: string; correlationId?: string; status?: number; errors?: unknown };

/** Mensagem de erro pt-BR das telas Due Diligence e Sanções. */
export function mensagemErroCompliance(err: unknown, tela = 'Compliance'): string {
  const e = err as Partial<ErroNormalizado> | null;
  let base: string;
  switch (e?.status) {
    case 0: base = 'Sem conexão com o servidor. Verifique sua rede e tente novamente.'; break;
    case 403: base = `Você não tem permissão para esta ação em ${tela}.`; break;
    case 404: base = 'Registro não encontrado.'; break;
    case 413: base = e?.message || 'Arquivo acima do tamanho máximo.'; break;
    default: base = e?.message || 'Ocorreu um erro inesperado.';
  }
  return e?.correlationId && !base.includes(e.correlationId) ? `${base} (código de correlação: ${e.correlationId})` : base;
}

function normalizar(tela: string) {
  return (err: unknown): Observable<never> => {
    const e = err as ErroNormalizado;
    if (e instanceof Error) {
      const n = new Error(mensagemErroCompliance(e, tela)) as ErroNormalizado;
      n.code = e.code; n.correlationId = e.correlationId; n.status = e.status; n.errors = e.errors;
      return throwError(() => n);
    }
    return throwError(() => err);
  };
}

function params(obj: Record<string, string | number | null | undefined>): HttpParams {
  let p = new HttpParams();
  for (const [k, v] of Object.entries(obj)) {
    if (v !== undefined && v !== null && String(v).trim() !== '') p = p.set(k, String(v).trim());
  }
  return p;
}

function arquivo(file: File): FormData {
  const fd = new FormData();
  fd.append('file', file, file.name);
  return fd;
}

/** Cliente real de /bff/compliance/due-diligence. Sem mock. */
@Injectable({ providedIn: 'root' })
export class DueDiligenceHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/compliance/due-diligence`;
  private readonly erro = normalizar('Due Diligence');

  listar(f: ScreeningFiltro, page = 0, size = 20): Observable<ScreeningPagina> {
    return this.http.get<ScreeningPagina>(this.api, { params: params({ ...f, page, size }) }).pipe(catchError(this.erro));
  }
  kpis(f: ScreeningFiltro): Observable<ScreeningKpis> {
    return this.http.get<ScreeningKpis>(`${this.api}/kpis`, { params: params({ q: f.q, tipoScreening: f.tipoScreening, risco: f.risco }) })
      .pipe(catchError(this.erro));
  }
  obter(id: string): Observable<ScreeningDetalhe> {
    return this.http.get<ScreeningDetalhe>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro));
  }
  criar(req: NovaScreeningEntrada): Observable<ScreeningDetalhe> {
    return this.http.post<ScreeningDetalhe>(this.api, req).pipe(catchError(this.erro));
  }
  resolver(id: string, req: ResolucaoEntrada): Observable<ScreeningDetalhe> {
    return this.http.post<ScreeningDetalhe>(`${this.api}/${encodeURIComponent(id)}/resolucao`, req).pipe(catchError(this.erro));
  }
  reverificar(id: string): Observable<ScreeningDetalhe> {
    return this.http.post<ScreeningDetalhe>(`${this.api}/${encodeURIComponent(id)}/reverificar`, null).pipe(catchError(this.erro));
  }
  anexarEvidencia(id: string, file: File): Observable<ScreeningArquivo> {
    return this.http.post<ScreeningArquivo>(`${this.api}/${encodeURIComponent(id)}/evidencias`, arquivo(file)).pipe(catchError(this.erro));
  }
  download(id: string, arquivoId: string): Observable<{ url: string }> {
    return this.http.get<{ url: string }>(`${this.api}/${encodeURIComponent(id)}/evidencias/${encodeURIComponent(arquivoId)}/download`)
      .pipe(catchError(this.erro));
  }
  entidades(): Observable<EntidadeCadastrada[]> {
    return this.http.get<EntidadeCadastrada[]>(`${this.api}/entidades`).pipe(catchError(this.erro));
  }
  analistas(): Observable<{ id: string; nome: string }[]> {
    return this.http.get<{ id: string; nome: string }[]>(`${this.api}/analistas`).pipe(catchError(this.erro));
  }
  csv(f: ScreeningFiltro): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.csv`, { params: params({ ...f }), responseType: 'blob' }).pipe(catchError(this.erro));
  }
}

/** Cliente real de /bff/compliance/sancoes. Sem mock. */
@Injectable({ providedIn: 'root' })
export class SancoesHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/compliance/sancoes`;
  private readonly erro = normalizar('Sanções');

  kpis(): Observable<SancoesKpis> {
    return this.http.get<SancoesKpis>(`${this.api}/kpis`).pipe(catchError(this.erro));
  }
  listar(f: SancoesFiltro, page = 0, size = 20): Observable<VerificacaoPagina> {
    return this.http.get<VerificacaoPagina>(this.api, { params: params({ ...f, page, size }) }).pipe(catchError(this.erro));
  }
  obter(id: string): Observable<VerificacaoDetalhe> {
    return this.http.get<VerificacaoDetalhe>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro));
  }
  novaVerificacao(req: NovaVerificacaoEntrada): Observable<VerificacaoSancao[]> {
    return this.http.post<VerificacaoSancao[]>(`${this.api}/nova-verificacao`, req).pipe(catchError(this.erro));
  }
  reverificar(id: string): Observable<VerificacaoSancao[]> {
    return this.http.post<VerificacaoSancao[]>(`${this.api}/${encodeURIComponent(id)}/reverificar`, null).pipe(catchError(this.erro));
  }
  decidir(id: string, status: string, justification: string, version: number): Observable<VerificacaoSancao> {
    return this.http.post<VerificacaoSancao>(`${this.api}/${encodeURIComponent(id)}/decisao`, { status, justification, version })
      .pipe(catchError(this.erro));
  }
  ia(id: string): Observable<IaResumo> {
    return this.http.get<IaResumo>(`${this.api}/${encodeURIComponent(id)}/ia`).pipe(catchError(this.erro));
  }
  listas(): Observable<ListaSancoes[]> {
    return this.http.get<ListaSancoes[]>(`${this.api}/listas`).pipe(catchError(this.erro));
  }
  criarLista(req: ListaEntrada): Observable<ListaSancoes> {
    return this.http.post<ListaSancoes>(`${this.api}/listas`, req).pipe(catchError(this.erro));
  }
  atualizarLista(id: string, req: ListaEntrada): Observable<ListaSancoes> {
    return this.http.put<ListaSancoes>(`${this.api}/listas/${encodeURIComponent(id)}`, req).pipe(catchError(this.erro));
  }
  importar(id: string, file: File, confirmarParcial = false): Observable<Importacao> {
    return this.http.post<Importacao>(`${this.api}/listas/${encodeURIComponent(id)}/importar`, arquivo(file),
      { params: params({ confirmarParcial: String(confirmarParcial) }) }).pipe(catchError(this.erro));
  }
  sincronizar(id: string): Observable<Importacao> {
    return this.http.post<Importacao>(`${this.api}/listas/${encodeURIComponent(id)}/sincronizar`, null).pipe(catchError(this.erro));
  }
  layout(): Observable<LayoutImportacao> {
    return this.http.get<LayoutImportacao>(`${this.api}/layout`).pipe(catchError(this.erro));
  }
  csv(f: SancoesFiltro): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.csv`, { params: params({ ...f }), responseType: 'blob' }).pipe(catchError(this.erro));
  }
  pdf(f: SancoesFiltro): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.pdf`, { params: params({ ...f }), responseType: 'blob' }).pipe(catchError(this.erro));
  }
}

/** Baixa um Blob como arquivo. */
export function baixarBlob(b: Blob, nome: string): void {
  const url = URL.createObjectURL(b);
  const a = document.createElement('a');
  a.href = url;
  a.download = nome;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
