import { InjectionToken, Provider } from '@angular/core';
import { IHedgeService } from './hedge-service.interface';
import { HedgeHttpService } from './hedge-http.service';

export const HEDGE_SERVICE = new InjectionToken<IHedgeService>('HedgeService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const hedgeServiceProvider: Provider = {
  provide: HEDGE_SERVICE,
  useClass: HedgeHttpService
};
