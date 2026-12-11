import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, catchError, map, shareReplay, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  IaResumo,
  MatrizPagina,
  MotorImpactoResultado,
  OcrResultado,
  RegulamentacaoArquivo,
  RegulamentacaoDetalhe,
  RegulamentacaoEntrada,
  RegulamentacaoFiltro,
  RegulamentacaoKpis,
  RegulamentacaoOpcoes,
  RegulamentacaoPagina,
} from '../../../types/regulamentacoes';
import { ReferenciasHttpService } from '../referencias/referencias-http.service';
import { RefOption } from '../referencias/referencias.types';

type ErroNormalizado = Error & { code?: string; correlationId?: string; status?: number; errors?: unknown };

/** Mensagem de erro em pt-BR para a tela Regulamentações. */
export function mensagemErroRegulamentacao(err: unknown): string {
  const e = err as Partial<ErroNormalizado> | null;
  let base: string;
  switch (e?.status) {
    case 0: base = 'Sem conexão com o servidor. Verifique sua rede e tente novamente.'; break;
    case 403: base = 'Você não tem permissão para esta ação em Regulamentações.'; break;
    case 404: base = 'Regulamentação não encontrada.'; break;
    default: base = e?.message || 'Ocorreu um erro inesperado.';
  }
  return e?.correlationId && !base.includes(e.correlationId) ? `${base} (código de correlação: ${e.correlationId})` : base;
}

/** Cliente HTTP real de /bff/compliance/regulamentacoes (contrato: docs/regulamentacoes-contract.md). Sem mock. */
@Injectable({ providedIn: 'root' })
export class RegulamentacoesHttpService {
  private readonly http = inject(HttpClient);
  private readonly referencias = inject(ReferenciasHttpService);
  private readonly api = `${environment.bffBaseUrl}/bff/compliance/regulamentacoes`;
  private readonly apiReferencias = `${environment.bffBaseUrl}/bff/referencias`;
  private opcoes$?: Observable<RegulamentacaoOpcoes>;
  private orgaos$?: Observable<(RefOption & { pais?: string | null })[]>;

  listar(f: RegulamentacaoFiltro = {}, page = 0, size = 20): Observable<RegulamentacaoPagina> {
    const params = this.params(f).set('page', page).set('size', size);
    return this.http.get<RegulamentacaoPagina>(this.api, { params }).pipe(catchError((e) => this.falha(e)));
  }

  kpis(): Observable<RegulamentacaoKpis> {
    return this.get(`${this.api}/kpis`);
  }

  matriz(pais?: string, produtoId?: string, page = 0, size = 20): Observable<MatrizPagina> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (pais) params = params.set('pais', pais);
    if (produtoId) params = params.set('produtoId', produtoId);
    return this.http.get<MatrizPagina>(`${this.api}/matriz`, { params }).pipe(catchError((e) => this.falha(e)));
  }

  obter(id: string): Observable<RegulamentacaoDetalhe> {
    return this.get(this.url(id));
  }

  criar(req: RegulamentacaoEntrada): Observable<RegulamentacaoDetalhe> {
    return this.http.post<RegulamentacaoDetalhe>(this.api, req).pipe(catchError((e) => this.falha(e)));
  }

  atualizar(id: string, req: RegulamentacaoEntrada): Observable<RegulamentacaoDetalhe> {
    return this.http.put<RegulamentacaoDetalhe>(this.url(id), req).pipe(catchError((e) => this.falha(e)));
  }

  /** Sem `id`: impacto consolidado das regulamentações ativas. */
  analisarImpacto(id?: string): Observable<MotorImpactoResultado> {
    const params = id ? new HttpParams().set('id', id) : undefined;
    return this.http.post<MotorImpactoResultado>(`${this.api}/analisar-impacto`, null, { params })
      .pipe(catchError((e) => this.falha(e)));
  }

  /** Preencher com IA: envia o documento e recebe sugestões para o formulário (nada é gravado). */
  preencherComIa(file: File): Observable<OcrResultado> {
    return this.http.post<OcrResultado>(`${this.api}/ocr`, this.form(file)).pipe(catchError((e) => this.falha(e)));
  }

  arquivos(id: string): Observable<RegulamentacaoArquivo[]> {
    return this.get(`${this.url(id)}/arquivos`);
  }

  anexar(id: string, file: File): Observable<RegulamentacaoArquivo> {
    return this.http.post<RegulamentacaoArquivo>(`${this.url(id)}/arquivos`, this.form(file))
      .pipe(catchError((e) => this.falha(e)));
  }

  download(id: string, arquivoId: string): Observable<{ url: string; expiresAt?: string }> {
    return this.get(`${this.url(id)}/arquivos/${encodeURIComponent(arquivoId)}/download`);
  }

  ocrAnexo(id: string, arquivoId: string): Observable<OcrResultado> {
    return this.http.post<OcrResultado>(`${this.url(id)}/arquivos/${encodeURIComponent(arquivoId)}/ocr`, null)
      .pipe(catchError((e) => this.falha(e)));
  }

  ia(id: string): Observable<IaResumo> {
    return this.get(`${this.url(id)}/ia`);
  }

  relatorioPdf(f: RegulamentacaoFiltro = {}): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.pdf`, { params: this.params(f), responseType: 'blob' })
      .pipe(catchError((e) => this.falha(e)));
  }

  opcoes(): Observable<RegulamentacaoOpcoes> {
    if (!this.opcoes$) {
      this.opcoes$ = this.http.get<RegulamentacaoOpcoes>(`${this.api}/opcoes`).pipe(shareReplay({ bufferSize: 1, refCount: false }));
    }
    return this.opcoes$.pipe(catchError((e) => { this.opcoes$ = undefined; return this.falha(e); }));
  }

  /** Produtos do Tenant (value = id, codigo = NCM). */
  produtos(): Observable<RefOption[]> {
    return this.http.get<{ id: string; nome: string; ncm?: string | null }[]>(`${this.api}/opcoes/produtos`).pipe(
      map((l) => (l ?? []).map((p) => ({ value: p.id, nome: p.nome, codigo: p.ncm ?? null }))),
      catchError((e) => this.falha(e)),
    );
  }

  /** Países (value = ISO alpha-2). */
  paises(): Observable<RefOption[]> {
    return this.referencias.paises().pipe(
      map((l) => l.filter((p) => !!p.codigo).map((p) => ({ value: p.codigo as string, nome: p.nome, codigo: p.codigo }))),
      catchError((e) => this.falha(e)),
    );
  }

  /** Órgãos reguladores (value = id, codigo = sigla, pais = ISO alpha-2 quando informado). */
  orgaosReguladores(): Observable<(RefOption & { pais?: string | null })[]> {
    if (!this.orgaos$) {
      this.orgaos$ = this.http.get<(RefOption & { pais?: string | null })[]>(`${this.apiReferencias}/orgaos-reguladores`)
        .pipe(map((l) => l ?? []), shareReplay({ bufferSize: 1, refCount: false }));
    }
    return this.orgaos$.pipe(catchError((e) => { this.orgaos$ = undefined; return this.falha(e); }));
  }

  // --- Internos ---

  private get<T>(url: string): Observable<T> {
    return this.http.get<T>(url).pipe(catchError((e) => this.falha(e)));
  }

  private url(id: string): string {
    return `${this.api}/${encodeURIComponent(id)}`;
  }

  private form(file: File): FormData {
    const fd = new FormData();
    fd.append('file', file, file.name);
    return fd;
  }

  private params(f: RegulamentacaoFiltro): HttpParams {
    let p = new HttpParams();
    const set = (k: string, v: string | null | undefined) => {
      if (v !== undefined && v !== null && v.trim() !== '') p = p.set(k, v.trim());
    };
    set('q', f.q);
    set('categoria', f.categoria);
    set('tipo', f.tipo);
    set('status', f.status);
    set('pais', f.pais);
    set('produtoId', f.produtoId);
    set('criticidade', f.criticidade);
    return p;
  }

  private falha(err: unknown): Observable<never> {
    const e = err as ErroNormalizado;
    if (e instanceof Error) {
      const n = new Error(mensagemErroRegulamentacao(e)) as ErroNormalizado;
      n.code = e.code;
      n.correlationId = e.correlationId;
      n.status = e.status;
      n.errors = e.errors;
      return throwError(() => n);
    }
    return throwError(() => err);
  }
}
