import { InjectionToken, Provider } from '@angular/core';
import { IDocumentsService } from './documents-service.interface';
import { DocumentsHttpService } from './documents-http.service';

export const DOCUMENTS_SERVICE = new InjectionToken<IDocumentsService>('DocumentsService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const documentsServiceProvider: Provider = {
  provide: DOCUMENTS_SERVICE,
  useClass: DocumentsHttpService
};
