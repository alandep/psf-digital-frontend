import { InjectionToken, inject } from '@angular/core';
import { IDueService } from './due-service.interface';
import { DueHttpService } from './due-http.service';

/** Sem mock: DU-E sempre usa o BFF real. */
export const DUE_SERVICE = new InjectionToken<IDueService>('DueService', {
  providedIn: 'root',
  factory: () => inject(DueHttpService)
});
