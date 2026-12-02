import { InjectionToken, inject } from '@angular/core';
import { ICertificadosService } from './certificados-service.interface';
import { CertificadosHttpService } from './certificados-http.service';

/** Sem mock: Certificados sempre usa o BFF real. */
export const CERTIFICADOS_SERVICE = new InjectionToken<ICertificadosService>('CertificadosService', {
  providedIn: 'root',
  factory: () => inject(CertificadosHttpService)
});
