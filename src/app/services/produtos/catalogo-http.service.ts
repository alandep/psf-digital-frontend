import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';
import {
  AIProductCreationRequest,
  AIProductCreationResponse,
  CatalogStatistics,
  DuplicateDetectionResult,
  Product,
  ProductFilterOptions,
  ProductFilters,
  ProductSmartSearchResult,
  ProductValidationResult
} from '../../../types/productCatalog';

/** GET /bff/produtos/catalogo/ncm/{codigo}: consulta à nomenclatura oficial (Portal Único Siscomex). */
export interface NcmConsulta {
  codigo: string | null;
  valido: boolean;
  descricao: string | null;
  hs: string | null;
  /** false quando a nomenclatura oficial não pôde ser baixada agora (validação não conclusiva). */
  disponivel: boolean;
  vigencia: string | null;
}

export interface NcmItem {
  codigo: string;
  descricao: string;
  descricaoCompleta: string;
}

export interface CotacaoMercado {
  currency: string;
  pair: string;
  rate: number;
  pctChange: number | null;
  sourceLabel: string | null;
  quotedAt: string | null;
}

export interface VersaoProduto {
  versao: number;
  resumo: string | null;
  campos: string | null;
  em: string;
  por: string | null;
}

/** Catálogo de Produtos no backend real (BFF /bff/produtos/catalogo, RBAC produtos/catalogo). */
@Injectable({ providedIn: 'root' })
export class CatalogoHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/produtos/catalogo`;
  private readonly erro = tratarErro('o catálogo de produtos', 'Produto não encontrado.');

  getProducts(filters?: ProductFilters): Observable<Product[]> {
    return this.http.post<Product[]>(`${this.api}/consulta`, filters ?? {}).pipe(catchError(this.erro));
  }

  getProductById(id: string): Observable<Product> {
    return this.http.get<Product>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro));
  }

  getVersions(id: string): Observable<VersaoProduto[]> {
    return this.http.get<VersaoProduto[]>(`${this.api}/${encodeURIComponent(id)}/versoes`).pipe(catchError(this.erro));
  }

  createProduct(product: Partial<Product>): Observable<Product> {
    return this.http.post<Product>(this.api, product).pipe(catchError(this.erro));
  }

  bulkCreateProducts(products: Partial<Product>[]): Observable<{
    success: number;
    failed: number;
    results: Product[];
    errors: { linha: number; codigo: string; erros: string }[];
  }> {
    return this.http
      .post<{ success: number; failed: number; results: Product[]; errors: { linha: number; codigo: string; erros: string }[] }>(
        `${this.api}/importacao`,
        { products }
      )
      .pipe(catchError(this.erro));
  }

  updateProduct(id: string, updates: Partial<Product>): Observable<Product> {
    return this.http.put<Product>(`${this.api}/${encodeURIComponent(id)}`, updates).pipe(catchError(this.erro));
  }

  /** INATIVADO quando o produto já foi usado em exportações/lotes; EXCLUIDO caso contrário. */
  deleteProduct(id: string): Observable<{ resultado: 'INATIVADO' | 'EXCLUIDO' }> {
    return this.http
      .delete<{ resultado: 'INATIVADO' | 'EXCLUIDO' }>(`${this.api}/${encodeURIComponent(id)}`)
      .pipe(catchError(this.erro));
  }

  createProductWithAI(request: AIProductCreationRequest): Observable<AIProductCreationResponse> {
    return this.http.post<AIProductCreationResponse>(`${this.api}/ia/criar`, request).pipe(catchError(this.erro));
  }

  enrichProductWithAI(productId: string): Observable<Product> {
    return this.http
      .post<Product>(`${this.api}/${encodeURIComponent(productId)}/ia/enriquecer`, {})
      .pipe(catchError(this.erro));
  }

  searchProductsWithAI(query: string): Observable<ProductSmartSearchResult> {
    return this.http
      .get<ProductSmartSearchResult>(`${this.api}/busca`, { params: { q: query } })
      .pipe(catchError(this.erro));
  }

  detectDuplicates(product: Partial<Product>): Observable<DuplicateDetectionResult> {
    return this.http.post<DuplicateDetectionResult>(`${this.api}/duplicados`, product).pipe(catchError(this.erro));
  }

  validateProduct(product: Partial<Product>): Observable<ProductValidationResult> {
    return this.http.post<ProductValidationResult>(`${this.api}/validacao`, product).pipe(catchError(this.erro));
  }

  getCatalogStatistics(): Observable<CatalogStatistics> {
    return this.http.get<CatalogStatistics>(`${this.api}/estatisticas`).pipe(catchError(this.erro));
  }

  getFilterOptions(): Observable<ProductFilterOptions> {
    return this.http.get<ProductFilterOptions>(`${this.api}/opcoes`).pipe(catchError(this.erro));
  }

  consultarNcm(codigo: string): Observable<NcmConsulta> {
    return this.http
      .get<NcmConsulta>(`${this.api}/ncm/${encodeURIComponent(codigo.replace(/\D/g, ''))}`)
      .pipe(catchError(this.erro));
  }

  /** Cotações reais em BRL (GET /bff/mercado/cotacoes, fonte e horário informados pelo backend). */
  cotacoes(moedas: string[]): Observable<CotacaoMercado[]> {
    return this.http
      .get<CotacaoMercado[]>(`${environment.bffBaseUrl}/bff/mercado/cotacoes`, { params: { moedas: moedas.join(',') } })
      .pipe(catchError(tratarErro('as cotações de câmbio')));
  }

  buscarNcm(q: string): Observable<NcmItem[]> {
    return this.http.get<NcmItem[]>(`${this.api}/ncm`, { params: { q } }).pipe(catchError(this.erro));
  }
}
