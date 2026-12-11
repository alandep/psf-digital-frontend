import { InjectionToken, Provider } from '@angular/core';
import { IImportadorService } from './importador-service.interface';
import { ImportadorHttpService } from './importador-http.service';

export const IMPORTADOR_SERVICE = new InjectionToken<IImportadorService>('ImportadorService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const importadorServiceProvider: Provider = {
  provide: IMPORTADOR_SERVICE,
  useClass: ImportadorHttpService
};
