import { InjectionToken, Provider } from '@angular/core';
import { IOnboardingService } from './onboarding-service.interface';
import { OnboardingHttpService } from './onboarding-http.service';

export const ONBOARDING_SERVICE = new InjectionToken<IOnboardingService>('OnboardingService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const onboardingServiceProvider: Provider = {
  provide: ONBOARDING_SERVICE,
  useClass: OnboardingHttpService
};