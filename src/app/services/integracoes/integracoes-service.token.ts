import { InjectionToken, inject } from '@angular/core';
import { IIntegracoesService } from './integracoes-service.interface';
import { IntegracoesHttpService } from './integracoes-http.service';

/** Sem mock: integrações governamentais sempre usam o BFF real. */
export const INTEGRACOES_SERVICE = new InjectionToken<IIntegracoesService>('IntegracoesService', {
  providedIn: 'root',
  factory: () => inject(IntegracoesHttpService)
});
