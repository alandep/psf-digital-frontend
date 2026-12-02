import { InjectionToken, inject } from '@angular/core';
import { IReferenciasService } from './referencias-service.interface';
import { ReferenciasHttpService } from './referencias-http.service';

/** Sem mock: cadastros de referência sempre vêm do BFF real. */
export const REFERENCIAS_SERVICE = new InjectionToken<IReferenciasService>('ReferenciasService', {
  providedIn: 'root',
  factory: () => inject(ReferenciasHttpService)
});
