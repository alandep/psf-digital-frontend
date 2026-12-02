import { InjectionToken, inject } from '@angular/core';
import { IBillsOfLadingService } from './bills-of-lading-service.interface';
import { BillsOfLadingHttpService } from './bills-of-lading-http.service';

/** Sem mock: Bill of Lading sempre usa o BFF real. */
export const BILLS_OF_LADING_SERVICE = new InjectionToken<IBillsOfLadingService>('BillsOfLadingService', {
  providedIn: 'root',
  factory: () => inject(BillsOfLadingHttpService)
});
