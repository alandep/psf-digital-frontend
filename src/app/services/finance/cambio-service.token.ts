import { InjectionToken, Provider } from '@angular/core';
import { ICambioService } from './cambio-service.interface';
import { CambioHttpService } from './cambio-http.service';

export const CAMBIO_SERVICE = new InjectionToken<ICambioService>('CambioService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const cambioServiceProvider: Provider = {
  provide: CAMBIO_SERVICE,
  useClass: CambioHttpService
};
