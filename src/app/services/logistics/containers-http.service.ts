import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  ContainerArquivo,
  ContainerArquivoDownload,
  ContainerDetalhe,
  ContainerEntrada,
  ContainerFiltros,
  ContainerIa,
  ContainerOcrAplicar,
  ContainerOcrResultado,
  ContainerPagina,
  ContainerResumoLista,
  ContainerStatusEntrada,
} from '../../../types/containers';
import { RefOption } from '../referencias/referencias.types';

/** Item de GET /bff/logistica/containers/opcoes/* (OpcaoReferenciaDTO). */
export interface ContainerOpcao { id: string; nome: string; }

export type ContainerOpcaoTipo = 'embarques' | 'navios' | 'bls' | 'produtos' | 'clientes' | 'portos';

/** Tipos de documento aceitos no upload (contrato, seção 5). */
export type ContainerDocKind = 'BILL_OF_LADING' | 'PACKING_LIST' | 'COMMERCIAL_INVOICE' | 'OUTRO';

/** Erro normalizado pelo errorInterceptor (mensagem pt-BR do backend + correlationId). */
export type ContainerHttpError = Error & { code?: string; correlationId?: string; status?: number };

/** Mensagem pt-BR para exibição, anexando o correlationId quando houver. */
export function containerErrorMessage(err: unknown, fallback = 'Não foi possível concluir a operação com Containers.'): string {
  const e = err as Partial<ContainerHttpError> | null | undefined;
  const base = e?.message?.trim() || fallback;
  return e?.correlationId ? `${base} (código de correlação: ${e.correlationId})` : base;
}

/** Cliente real de /bff/logistica/containers (docs/containers-contract.md). */
@Injectable({ providedIn: 'root' })
export class ContainersHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/logistica/containers`;

  private params(f: ContainerFiltros = {}, opts: { paginar: boolean; ordenar: boolean; status: boolean }): HttpParams {
    let p = new HttpParams();
    const set = (k: string, v: string | number | undefined | null) => {
      if (v !== undefined && v !== null && String(v).trim() !== '') p = p.set(k, String(v).trim());
    };
    set('q', f.q);
    set('tamanho', f.tamanho);
    set('tipo', f.tipo);
    set('navioId', f.navioId);
    if (opts.status) set('status', f.status);
    if (opts.ordenar) set('sort', f.sort);
    if (opts.paginar) {
      set('page', f.page);
      set('size', f.size);
    }
    return p;
  }

  private url(id: string, ...resto: string[]): string {
    return [this.api, encodeURIComponent(id), ...resto].join('/');
  }

  /** Lista paginada no servidor. */
  listar(filtros: ContainerFiltros = {}): Observable<ContainerPagina> {
    return this.http.get<ContainerPagina>(this.api, { params: this.params(filtros, { paginar: true, ordenar: true, status: true }) });
  }

  /** KPIs e chips do conjunto filtrado, sem o filtro de status. */
  resumo(filtros: ContainerFiltros = {}): Observable<ContainerResumoLista> {
    return this.http.get<ContainerResumoLista>(`${this.api}/resumo`, {
      params: this.params(filtros, { paginar: false, ordenar: false, status: false }),
    });
  }

  obter(id: string): Observable<ContainerDetalhe> {
    return this.http.get<ContainerDetalhe>(this.url(id));
  }

  criar(req: ContainerEntrada): Observable<ContainerDetalhe> {
    return this.http.post<ContainerDetalhe>(this.api, req);
  }

  atualizar(id: string, req: ContainerEntrada): Observable<ContainerDetalhe> {
    return this.http.put<ContainerDetalhe>(this.url(id), req);
  }

  mudarStatus(id: string, req: ContainerStatusEntrada): Observable<ContainerDetalhe> {
    return this.http.post<ContainerDetalhe>(this.url(id, 'status'), req);
  }

  /** Texto "Gerado por IA" (usa a franquia de IA do Tenant; falha da IA vira aiNotice). */
  ia(id: string): Observable<ContainerIa> {
    return this.http.get<ContainerIa>(this.url(id, 'ia'));
  }

  // --- Anexos e OCR ---

  arquivos(id: string): Observable<ContainerArquivo[]> {
    return this.http.get<ContainerArquivo[]>(this.url(id, 'arquivos'));
  }

  enviarArquivo(id: string, file: File, docKind: ContainerDocKind): Observable<ContainerArquivo> {
    const body = new FormData();
    body.append('file', file, file.name);
    body.append('docKind', docKind);
    return this.http.post<ContainerArquivo>(this.url(id, 'arquivos'), body);
  }

  baixarArquivo(id: string, arquivoId: string): Observable<ContainerArquivoDownload> {
    return this.http.get<ContainerArquivoDownload>(this.url(id, 'arquivos', encodeURIComponent(arquivoId), 'download'));
  }

  executarOcr(id: string, arquivoId: string): Observable<ContainerOcrResultado> {
    return this.http.post<ContainerOcrResultado>(this.url(id, 'arquivos', encodeURIComponent(arquivoId), 'ocr'), null);
  }

  /** Aplica somente os campos aceitos explicitamente pelo usuário. */
  aplicarOcr(id: string, arquivoId: string, req: ContainerOcrAplicar): Observable<ContainerDetalhe> {
    return this.http.post<ContainerDetalhe>(this.url(id, 'arquivos', encodeURIComponent(arquivoId), 'ocr', 'aplicar'), req);
  }

  // --- Exportação (servidor; mesmos filtros, todas as páginas) ---

  relatorioCsv(filtros: ContainerFiltros = {}): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.csv`, {
      params: this.params(filtros, { paginar: false, ordenar: true, status: true }),
      responseType: 'blob',
    });
  }

  relatorioPdf(filtros: ContainerFiltros = {}): Observable<Blob> {
    return this.http.get(`${this.api}/relatorio.pdf`, {
      params: this.params(filtros, { paginar: false, ordenar: true, status: true }),
      responseType: 'blob',
    });
  }

  // --- Combos (Combo_Referencia) ---

  opcoes(tipo: ContainerOpcaoTipo): Observable<ContainerOpcao[]> {
    return this.http.get<ContainerOpcao[]>(`${this.api}/opcoes/${tipo}`);
  }

  /** Opções já no formato dos componentes de combo (`value` = id). */
  opcoesRef(tipo: ContainerOpcaoTipo): Observable<RefOption[]> {
    return this.opcoes(tipo).pipe(map((l) => (l ?? []).map((o) => ({ value: o.id, nome: o.nome }))));
  }
}
