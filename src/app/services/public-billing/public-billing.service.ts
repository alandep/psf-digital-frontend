import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  ApiAddon,
  ApiPlan,
  BillingIntervalCode,
  BillingPlanCode,
  CheckoutRequest,
  CheckoutResponse,
  CouponValidation,
  DemoRequestBody
} from '../../../types/billing-api';

/**
 * Endpoints públicos (pré-login) de billing: /bff/public/signup/**.
 * Sem CSRF; o checkout abre a sessão HTTP (igual ao signup).
 */
@Injectable({ providedIn: 'root' })
export class PublicBillingService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.bffBaseUrl}/bff/public/signup`;

  getPlans(): Observable<ApiPlan[]> {
    return this.http.get<ApiPlan[]>(`${this.base}/planos`);
  }

  getAddons(): Observable<ApiAddon[]> {
    return this.http.get<ApiAddon[]>(`${this.base}/pacotes`);
  }

  validateCoupon(code: string, plan: BillingPlanCode, interval: BillingIntervalCode): Observable<CouponValidation> {
    const params = new HttpParams().set('plan', plan).set('interval', interval);
    return this.http.get<CouponValidation>(`${this.base}/cupom/${encodeURIComponent(code.trim())}`, { params });
  }

  requestDemo(body: DemoRequestBody): Observable<{ ok: boolean }> {
    const utm = utmCapturada();
    return this.http.post<{ ok: boolean }>(`${this.base}/demo`, { ...body, utmSource: utm.source, utmCampaign: utm.campaign });
  }

  checkout(body: CheckoutRequest): Observable<CheckoutResponse> {
    return this.http.post<CheckoutResponse>(`${this.base}/checkout`, body);
  }
}

/** Guarda utm_source/utm_campaign da URL de entrada (sessao) para atribuir o lead ao canal de aquisicao. */
export function capturarUtm(): void {
  try {
    const p = new URLSearchParams(window.location.search);
    const source = p.get('utm_source');
    if (source) {
      sessionStorage.setItem('eip_utm', JSON.stringify({ source: source.slice(0, 60), campaign: (p.get('utm_campaign') ?? '').slice(0, 60) || null }));
    } else if (!sessionStorage.getItem('eip_utm') && document.referrer) {
      const host = new URL(document.referrer).hostname;
      const ref = /google\./.test(host) ? 'GOOGLE' : /linkedin\./.test(host) ? 'LINKEDIN' : /facebook\.|fb\./.test(host) ? 'FACEBOOK'
        : /instagram\./.test(host) ? 'INSTAGRAM' : /youtube\./.test(host) ? 'YOUTUBE' : null;
      if (ref) { sessionStorage.setItem('eip_utm', JSON.stringify({ source: ref, campaign: null })); }
    }
  } catch { /* sessionStorage indisponivel */ }
}

export function utmCapturada(): { source: string | null; campaign: string | null } {
  try {
    const v = JSON.parse(sessionStorage.getItem('eip_utm') ?? 'null') as { source: string; campaign: string | null } | null;
    return { source: v?.source ?? null, campaign: v?.campaign ?? null };
  } catch { return { source: null, campaign: null }; }
}
