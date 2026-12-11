import { InjectionToken, Provider } from '@angular/core';
import { IEmpresaService } from './empresa-service.interface';
import { EmpresaHttpService } from './empresa-http.service';

export const EMPRESA_SERVICE = new InjectionToken<IEmpresaService>('EmpresaService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const empresaServiceProvider: Provider = {
  provide: EMPRESA_SERVICE,
  useClass: EmpresaHttpService
};