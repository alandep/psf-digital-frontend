import { Component, OnInit, inject } from '@angular/core';
import { PublicidadeHttpService } from '../../../services/super-admin/publicidade-http.service';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { PublicHeaderComponent } from '../public-header/public-header.component';
import { PublicFooterComponent } from '../public-footer/public-footer.component';
import { PublicSiteService } from '../../../services/public-site/public-site.service';
import { PublicBillingService } from '../../../services/public-billing/public-billing.service';
import { forkJoin, of } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { SaasPlan } from '../../../../types/saas-billing';
import { HomePublicData, IMPACT_STYLES, TYPE_LABELS } from '../../../../types/intelligence';

interface FxCard {
  id: string;
  pair: string;
  value: number;
  changePercent: number;
  up: boolean;
  reference: string;
  source: string;
  updatedAt: Date;
}

interface TeaserCard {
  id: string;
  slug: string;
  typeLabel: string;
  impactLabel: string;
  impactIcon: string;
  impactColor: string;
  impactBg: string;
  title: string;
  summary: string;
}

interface PlanCard {
  code: string;
  name: string;
  /** null = sob consulta. */
  price: number | null;
  highlighted: boolean;
  badge: string;
}

interface Feature {
  icon: string;
  title: string;
  desc: string;
}

@Component({
  selector: 'app-home-public',
  standalone: true,
  imports: [
    CommonModule, RouterModule, MatIconModule,
    MatProgressSpinnerModule,
    PublicHeaderComponent, PublicFooterComponent,
  ],
  templateUrl: './home-public.component.html',
  styleUrls: ['./home-public.component.scss'],
})
export class HomePublicComponent implements OnInit {
  private site = inject(PublicSiteService);
  private publicidade = inject(PublicidadeHttpService);
  /** URL de clique rastreada do anuncio PATROCINADO real (null sem campanha ativa). */
  sponsoredUrl: string | null = null;
  private billing = inject(PublicBillingService);

  isLoading = true;
  /** Derivado das chamadas reais da home (feed, cotações e planos). */
  statusLabel = '';
  statusOk = true;

  fxCards: FxCard[] = [];
  teaserItems: TeaserCard[] = [];
  sponsored: HomePublicData['sponsored'] = null;

  trustItems = [
    { icon: 'groups', label: 'Usuários ilimitados' },
    { icon: 'auto_awesome', label: 'IA integrada' },
    { icon: 'lock', label: 'Dados da sua empresa protegidos' },
    { icon: 'download', label: 'Portabilidade de dados' },
    { icon: 'verified_user', label: 'Compliance e auditoria' },
  ];

  features: Feature[] = [
    { icon: 'inventory_2', title: 'Operações de Exportação', desc: 'Gerencie pedidos, embarques e status em um único lugar.' },
    { icon: 'smart_toy', title: 'AI Hub', desc: 'Inteligência integrada para agilizar decisões e documentos.' },
    { icon: 'description', title: 'Documentos', desc: 'DU-E, invoices, packing list e certificados centralizados.' },
    { icon: 'local_shipping', title: 'Logística', desc: 'Portos, navios, containers e transportadoras conectados.' },
    { icon: 'account_balance', title: 'Financeiro', desc: 'Câmbio, pagamentos, trade finance e hedge.' },
    { icon: 'verified_user', title: 'Compliance', desc: 'Licenças, sanções, auditoria e due diligence.' },
  ];

  planCards: PlanCard[] = [];

  steps = [
    { n: 1, icon: 'business', label: 'Cadastre sua empresa' },
    { n: 2, icon: 'inventory_2', label: 'Configure produtos e clientes' },
    { n: 3, icon: 'flight_takeoff', label: 'Crie sua exportação' },
    { n: 4, icon: 'track_changes', label: 'Acompanhe todo o processo' },
    { n: 5, icon: 'auto_awesome', label: 'Use a IA em cada etapa' },
  ];

  ngOnInit(): void {
    forkJoin({
      feed: this.site.feed().pipe(catchError(() => of(null))),
      fx: this.site.cotacoes().pipe(catchError(() => of(null))),
      planos: this.billing.getPlans().pipe(catchError(() => of(null)))
    }).subscribe(({ feed, fx, planos }) => {
      const ok = feed !== null && fx !== null && planos !== null;
      this.statusOk = ok;
      this.statusLabel = ok ? 'Plataforma operando normalmente' : 'Alguns serviços estão instáveis';
      this.fxCards = (fx ?? []).map((f) => ({
        id: f.pair || f.currency,
        pair: f.pair || `${f.currency}/BRL`,
        value: Number(f.rate),
        changePercent: Number(f.pctChange ?? 0),
        up: Number(f.pctChange ?? 0) >= 0,
        reference: 'Comercial (BRL)',
        source: f.sourceLabel ?? '',
        updatedAt: f.quotedAt ? new Date(f.quotedAt) : new Date()
      }));
      this.teaserItems = (feed ?? [])
        .filter((i) => ['ALERT', 'NEWS', 'OPPORTUNITY', 'REGULATION'].includes(i.type))
        .slice(0, 3)
        .map((i) => {
          const s = IMPACT_STYLES[i.impactLevel] ?? IMPACT_STYLES.INFORMATIONAL;
          return {
            id: i.id,
            slug: i.slug,
            typeLabel: TYPE_LABELS[i.type],
            impactLabel: s.label,
            impactIcon: s.icon,
            impactColor: s.color,
            impactBg: s.bg,
            title: i.title,
            summary: i.summary
          };
        });
      this.planCards = (planos ?? []).map((p) => ({
        code: p.code,
        name: p.name,
        price: p.code === 'ENTERPRISE' || !p.monthlyPrice ? null : Number(p.monthlyPrice),
        highlighted: p.highlighted,
        badge: p.highlighted ? 'Mais escolhido' : ''
      }));
      this.isLoading = false;
    });
    // Anúncio PATROCINADO real (campanha ativa em Home -> Intelligence); sem campanha, o card não aparece.
    this.publicidade.anuncio('HOME_INTELLIGENCE').subscribe({
      next: (a) => {
        this.sponsored = a ? { advertiser: a.anunciante, headline: a.titulo, description: a.descricao ?? '', ctaLabel: a.cta } : null;
        this.sponsoredUrl = a ? this.publicidade.urlClique(a) : null;
      },
      error: () => { this.sponsored = null; }
    });
  }

  trackById(_: number, item: { id: string }): string { return item.id; }
  trackByCode(_: number, item: { code: string }): string { return item.code; }
  trackByStep(_: number, s: { n: number }): number { return s.n; }
}
