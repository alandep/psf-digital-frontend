import { InjectionToken, inject } from '@angular/core';
import { IReService } from './re-service.interface';
import { ReHttpService } from './re-http.service';

/** Sem mock: o RE sempre usa o BFF real. */
export const RE_SERVICE = new InjectionToken<IReService>('ReService', {
  providedIn: 'root',
  factory: () => inject(ReHttpService)
});
