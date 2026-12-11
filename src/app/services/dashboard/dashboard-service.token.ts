import { InjectionToken, Provider } from '@angular/core';
import { IDashboardService } from './dashboard-service.interface';
import { DashboardHttpService } from './dashboard-http.service';

export const DASHBOARD_SERVICE = new InjectionToken<IDashboardService>('DashboardService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const dashboardServiceProvider: Provider = {
  provide: DASHBOARD_SERVICE,
  useClass: DashboardHttpService
};
