import { InjectionToken, inject } from '@angular/core';
import { IInvoicesService } from './invoices-service.interface';
import { InvoicesHttpService } from './invoices-http.service';

/** Sem mock: Invoice sempre usa o BFF real. */
export const INVOICES_SERVICE = new InjectionToken<IInvoicesService>('InvoicesService', {
  providedIn: 'root',
  factory: () => inject(InvoicesHttpService)
});
