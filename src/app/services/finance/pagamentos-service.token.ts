import { InjectionToken, Provider } from '@angular/core';
import { IPagamentosService } from './pagamentos-service.interface';
import { PagamentosHttpService } from './pagamentos-http.service';

export const PAGAMENTOS_SERVICE = new InjectionToken<IPagamentosService>('PagamentosService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const pagamentosServiceProvider: Provider = {
  provide: PAGAMENTOS_SERVICE,
  useClass: PagamentosHttpService
};
