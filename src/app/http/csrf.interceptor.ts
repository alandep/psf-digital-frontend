import { HttpInterceptorFn, HttpResponse } from '@angular/common/http';
import { tap } from 'rxjs';

// Cookie-based CSRF for mutating /bff/** writes (except CSRF-exempt
// /bff/auth/**). Mirrors the token into the 'X-XSRF-TOKEN' header.
//
// Token source: same-origin (local dev) the 'XSRF-TOKEN' cookie is readable. Cross-site
// (iaexport.com.br -> Cloud Run run.app) it is NOT: the cookie belongs to the backend's
// domain. The backend therefore also echoes the token in the 'X-XSRF-TOKEN' response header
// (exposed via CORS to the allowed origin only); it is captured here from every /bff response
// and kept in memory. Guards against SSR where document is unavailable.
const MUTATING = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);
const HEADER = 'X-XSRF-TOKEN';
let tokenDoServidor: string | null = null;

function readCookie(name: string): string | null {
  if (typeof document === 'undefined') {
    return null;
  }
  const match = document.cookie
    .split('; ')
    .find((row) => row.startsWith(name + '='));
  return match ? decodeURIComponent(match.split('=').slice(1).join('=')) : null;
}

function capturar(headers: { get(name: string): string | null } | null | undefined): void {
  const t = headers?.get(HEADER);
  if (t) { tokenDoServidor = t; }
}

export const csrfInterceptor: HttpInterceptorFn = (req, next) => {
  const isBff = req.url.startsWith('/bff') || req.url.includes('/bff/');
  if (!isBff) {
    return next(req);
  }
  const isAuth = req.url.includes('/bff/auth/');
  let out = req;
  if (!isAuth && MUTATING.has(req.method.toUpperCase())) {
    const token = readCookie('XSRF-TOKEN') ?? tokenDoServidor;
    if (token) {
      out = req.clone({ setHeaders: { [HEADER]: token } });
    }
  }
  return next(out).pipe(tap({
    next: (ev) => { if (ev instanceof HttpResponse) { capturar(ev.headers); } },
    error: (err: { headers?: { get(name: string): string | null } }) => capturar(err?.headers)
  }));
};
