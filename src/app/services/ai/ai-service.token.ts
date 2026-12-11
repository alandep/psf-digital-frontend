import { InjectionToken, Provider } from '@angular/core';
import { IAiService } from './ai-service.interface';
import { AiHttpService } from './ai-http.service';

export const AI_SERVICE = new InjectionToken<IAiService>('AiService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const aiServiceProvider: Provider = {
  provide: AI_SERVICE,
  useClass: AiHttpService
};
