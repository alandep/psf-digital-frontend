import { InjectionToken, Provider } from '@angular/core';
import { IProdutoService } from './produto-service.interface';
import { ProdutoHttpService } from './produto-http.service';

export const PRODUTO_SERVICE = new InjectionToken<IProdutoService>('ProdutoService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const produtoServiceProvider: Provider = {
  provide: PRODUTO_SERVICE,
  useClass: ProdutoHttpService
};
