import { InjectionToken, Provider } from '@angular/core';
import { ISubscriptionService } from './subscription-service.interface';
import { SubscriptionHttpService } from './subscription-http.service';

export const SUBSCRIPTION_SERVICE = new InjectionToken<ISubscriptionService>('SubscriptionService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const subscriptionServiceProvider: Provider = {
  provide: SUBSCRIPTION_SERVICE,
  useClass: SubscriptionHttpService
};
