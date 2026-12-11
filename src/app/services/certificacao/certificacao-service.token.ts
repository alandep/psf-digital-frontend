import { InjectionToken, Provider } from '@angular/core';
import { ICertificacaoService } from './certificacao-service.interface';
import { CertificacaoHttpService } from './certificacao-http.service';

export const CERTIFICACAO_SERVICE = new InjectionToken<ICertificacaoService>('CertificacaoService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).

export const certificacaoServiceProvider: Provider = {
  provide: CERTIFICACAO_SERVICE,
  useClass: CertificacaoHttpService
};
