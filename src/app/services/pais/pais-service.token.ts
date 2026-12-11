import { InjectionToken, Provider } from '@angular/core';
import { IPaisService } from './pais-service.interface';
import { PaisHttpService } from './pais-http.service';

export const PAIS_SERVICE = new InjectionToken<IPaisService>('PaisService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const paisServiceProvider: Provider = {
  provide: PAIS_SERVICE,
  useClass: PaisHttpService
};
