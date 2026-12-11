import { InjectionToken, Provider } from '@angular/core';
import { IAuthFlowService } from './auth-flow.interface';
import { AuthFlowHttpService } from './auth-flow-http.service';

export const AUTH_FLOW_SERVICE = new InjectionToken<IAuthFlowService>('AuthFlowService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const authFlowServiceProvider: Provider = {
  provide: AUTH_FLOW_SERVICE,
  useClass: AuthFlowHttpService
};
