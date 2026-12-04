import { InjectionToken, Provider } from '@angular/core';
import { ILogisticsService } from './logistics-service.interface';
import { LogisticsHttpService } from './logistics-http.service';

export const LOGISTICS_SERVICE = new InjectionToken<ILogisticsService>('LogisticsService');

// Sempre resolve a implementação HTTP (backend BFF), sem flag de ambiente.
export const logisticsServiceProvider: Provider = {
  provide: LOGISTICS_SERVICE,
  useClass: LogisticsHttpService
};
