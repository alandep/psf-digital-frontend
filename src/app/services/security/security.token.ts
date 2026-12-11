import { InjectionToken, inject } from '@angular/core';
import { ISecurityService } from './security.interface';
import { SecurityHttpService } from './security-http.service';

export const SECURITY_SERVICE = new InjectionToken<ISecurityService>('SecurityService', {
  providedIn: 'root',
  factory: () => inject(SecurityHttpService)
});
