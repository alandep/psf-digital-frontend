import { InjectionToken, Provider } from '@angular/core';
import { ISignupService } from './signup-service.interface';
import { SignupHttpService } from './signup-http.service';

export const SIGNUP_SERVICE = new InjectionToken<ISignupService>('SignupService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const signupServiceProvider: Provider = {
  provide: SIGNUP_SERVICE,
  useClass: SignupHttpService
};