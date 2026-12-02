import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, map, shareReplay } from 'rxjs';
import { environment } from '../../../environments/environment';
import { PAIS_SERVICE } from '../pais/pais-service.token';
import { ImportadorHttpService } from '../importador/importador-http.service';
import { ProdutoHttpService } from '../produto/produto-http.service';
import { IReferenciasService } from './referencias-service.interface';
import { CodigoDescricao, PortoReferencia, RefOption, TipoPorto } from './referencias.types';

/** Cliente do BFF /bff/referencias com cache em memória (shareReplay) por consulta. */
@Injectable({ providedIn: 'root' })
export class ReferenciasHttpService implements IReferenciasService {
  private readonly http = inject(HttpClient);
  private readonly paisSvc = inject(PAIS_SERVICE);
  private readonly importadorSvc = inject(ImportadorHttpService);
  private readonly produtoSvc = inject(ProdutoHttpService);
  private readonly api = `${environment.bffBaseUrl}/bff/referencias`;
  private readonly cache = new Map<string, Observable<RefOption[]>>();

  private cached(key: string, factory: () => Observable<RefOption[]>): Observable<RefOption[]> {
    let obs = this.cache.get(key);
    if (!obs) {
      obs = factory().pipe(shareReplay({ bufferSize: 1, refCount: false }));
      this.cache.set(key, obs);
    }
    return obs;
  }

  /** Falhas não ficam em cache: a próxima chamada tenta de novo. */
  private codigoDescricao(path: string): Observable<RefOption[]> {
    return this.cached(path, () =>
      this.http.get<CodigoDescricao[]>(`${this.api}/${path}`).pipe(
        map((l) => (l ?? []).map((i) => ({ value: i.codigo, nome: i.descricao, codigo: i.codigo })))
      )
    );
  }

  paises(): Observable<RefOption[]> {
    return this.cached('paises', () =>
      this.paisSvc.listar().pipe(
        map((l) => (l ?? []).map((p) => ({ value: p.namePt, nome: p.namePt, codigo: p.alpha2 })))
      )
    );
  }

  portos(tipo?: TipoPorto, pais?: string): Observable<RefOption[]> {
    const key = `portos|${tipo ?? ''}|${pais ?? ''}`;
    return this.cached(key, () => {
      let params = new HttpParams();
      if (tipo) params = params.set('tipo', tipo);
      if (pais) params = params.set('pais', pais);
      return this.http.get<PortoReferencia[]>(`${this.api}/portos`, { params }).pipe(
        map((l) => (l ?? []).map((p) => ({ value: p.codigo, nome: p.nome, codigo: p.codigo })))
      );
    });
  }

  incoterms(): Observable<RefOption[]> { return this.codigoDescricao('incoterms'); }
  modais(): Observable<RefOption[]> { return this.codigoDescricao('modais'); }
  unidades(): Observable<RefOption[]> { return this.codigoDescricao('unidades'); }
  moedas(): Observable<RefOption[]> { return this.codigoDescricao('moedas'); }

  importadores(): Observable<RefOption[]> {
    return this.cached('importadores', () =>
      this.importadorSvc.listar().pipe(
        map((l) => (l ?? []).filter((i) => !!i.name).map((i) => ({ value: i.name, nome: i.name, codigo: i.document ?? null })))
      )
    );
  }

  produtos(): Observable<RefOption[]> {
    return this.cached('produtos', () =>
      this.produtoSvc.listar().pipe(
        map((l) => (l ?? []).filter((p) => !!p.name).map((p) => ({ value: p.name as string, nome: p.name as string, codigo: p.ncm })))
      )
    );
  }
}
