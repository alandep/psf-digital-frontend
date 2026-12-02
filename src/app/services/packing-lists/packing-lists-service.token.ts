import { InjectionToken, inject } from '@angular/core';
import { IPackingListsService } from './packing-lists-service.interface';
import { PackingListsHttpService } from './packing-lists-http.service';

/** Sem mock: Packing List sempre usa o BFF real. */
export const PACKING_LISTS_SERVICE = new InjectionToken<IPackingListsService>('PackingListsService', {
  providedIn: 'root',
  factory: () => inject(PackingListsHttpService)
});
