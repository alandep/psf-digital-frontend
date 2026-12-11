import { InjectionToken, Provider } from '@angular/core';
import { IAdminUsuarioService } from './admin-usuario-service.interface';
import { AdminUsuarioHttpService } from './admin-usuario-http.service';

export const ADMIN_USUARIO_SERVICE = new InjectionToken<IAdminUsuarioService>('AdminUsuarioService');

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export const adminUsuarioServiceProvider: Provider = {
  provide: ADMIN_USUARIO_SERVICE,
  useClass: AdminUsuarioHttpService
};