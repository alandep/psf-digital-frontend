import { InjectionToken, Provider } from '@angular/core';
import { ILocalidadeService } from './localidade-service.interface';
import { LocalidadeHttpService } from './localidade-http.service';

export const LOCALIDADE_SERVICE = new InjectionToken<ILocalidadeService>('LocalidadeService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const localidadeServiceProvider: Provider = {
  provide: LOCALIDADE_SERVICE,
  useClass: LocalidadeHttpService
};