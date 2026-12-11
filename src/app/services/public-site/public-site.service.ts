import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { environment } from '../../../environments/environment';
import { ImpactLevel, IntelligenceItem, IntelligenceType } from '../../../types/intelligence';

interface FeedItemView {
  id: string;
  type: IntelligenceType;
  title: string;
  slug: string;
  summary: string;
  country: string | null;
  sector: string | null;
  commodity: string | null;
  impactLevel: ImpactLevel | null;
  aiGenerated: boolean;
}

interface ItemDetailView {
  id: string;
  type: IntelligenceType;
  title: string;
  slug: string;
  conteudo: string | null;
  fonte: string | null;
  resumo: string | null;
  analiseEip: string | null;
  country: string | null;
  sector: string | null;
  commodity: string | null;
  impactLevel: ImpactLevel | null;
  aiGerado: boolean;
}

/** GET /bff/public/mercado/cotacoes (BRL por unidade). */
export interface CotacaoPublica {
  currency: string;
  pair: string;
  rate: number;
  pctChange: number | null;
  sourceLabel: string | null;
  quotedAt: string | null;
}

/** Conteúdo real do site público: feed curado de inteligência (CMS) e cotações. Sem autenticação. */
@Injectable({ providedIn: 'root' })
export class PublicSiteService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/public`;

  feed(type?: IntelligenceType): Observable<IntelligenceItem[]> {
    const params: Record<string, string> = type ? { type } : {};
    return this.http
      .get<FeedItemView[]>(`${this.api}/intelligence`, { params })
      .pipe(map((l) => (l ?? []).map((i) => this.deFeed(i))));
  }

  private deFeed(x: FeedItemView): IntelligenceItem {
      return {
        id: x.id,
        slug: x.slug,
        type: x.type,
        title: x.title,
        summary: x.summary ?? '',
        sourceName: '',
        country: x.country ?? undefined,
        sector: x.sector ?? undefined,
        commodity: x.commodity ?? undefined,
        impactLevel: x.impactLevel ?? 'INFORMATIONAL',
        aiGenerated: x.aiGenerated,
        publishedAt: undefined as unknown as Date
      };
  }

  item(x: string): Observable<IntelligenceItem> {
    return this.http.get<ItemDetailView>(`${this.api}/intelligence/${encodeURIComponent(x)}`).pipe(
      map((d) => ({
        id: d.id,
        slug: d.slug,
        type: d.type,
        title: d.title,
        summary: d.resumo ?? d.conteudo ?? '',
        sourceName: d.fonte ?? '',
        country: d.country ?? undefined,
        sector: d.sector ?? undefined,
        commodity: d.commodity ?? undefined,
        impactLevel: d.impactLevel ?? 'INFORMATIONAL',
        aiGenerated: d.aiGerado,
        publishedAt: undefined as unknown as Date,
        aiAnalysis: d.analiseEip ?? undefined
      }))
    );
  }

  cotacoes(): Observable<CotacaoPublica[]> {
    return this.http.get<CotacaoPublica[]>(`${this.api}/mercado/cotacoes`);
  }
}
