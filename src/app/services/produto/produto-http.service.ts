import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { IProdutoService } from './produto-service.interface';
import { environment } from '../../../environments/environment';
import { Produto, NovoProduto } from '../../../types/produto';

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
@Injectable({
  providedIn: 'root'
})
export class ProdutoHttpService implements IProdutoService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/produtos`;

  listar(): Observable<Produto[]> {
    return this.http.get<Produto[]>(this.api);
  }

  criar(payload: NovoProduto): Observable<Produto> {
    return this.http.post<Produto>(this.api, payload);
  }
}
