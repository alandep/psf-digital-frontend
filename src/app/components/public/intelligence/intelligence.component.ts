import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router, RouterModule } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { PublicHeaderComponent } from '../public-header/public-header.component';
import { PublicFooterComponent } from '../public-footer/public-footer.component';
import { PublicSiteService } from '../../../services/public-site/public-site.service';
import {
  IntelligenceItem, IntelligenceType, IMPACT_STYLES, TYPE_LABELS,
} from '../../../../types/intelligence';

interface FeedCard {
  id: string;
  slug: string;
  type: IntelligenceType;
  typeLabel: string;
  impactLabel: string;
  impactIcon: string;
  impactColor: string;
  impactBg: string;
  title: string;
  summary: string;
  sourceName: string;
  publishedAt: Date;
  aiGenerated: boolean;
}

interface FilterChip {
  key: 'ALL' | IntelligenceType;
  label: string;
  icon: string;
}

@Component({
  selector: 'app-intelligence',
  standalone: true,
  imports: [
    CommonModule, RouterModule, MatIconModule, MatProgressSpinnerModule,
    PublicHeaderComponent, PublicFooterComponent,
  ],
  templateUrl: './intelligence.component.html',
  styleUrls: ['./intelligence.component.scss'],
})
export class IntelligenceComponent implements OnInit {
  private intelligence = inject(PublicSiteService);
  private router = inject(Router);

  isLoading = true;
  erro = false;
  activeFilter: 'ALL' | IntelligenceType = 'ALL';

  chips: FilterChip[] = [
    { key: 'ALL', label: 'Todos', icon: 'apps' },
    { key: 'FX', label: 'Câmbio', icon: 'currency_exchange' },
    { key: 'ALERT', label: 'Alertas', icon: 'warning_amber' },
    { key: 'NEWS', label: 'Notícias', icon: 'newspaper' },
    { key: 'OPPORTUNITY', label: 'Oportunidades', icon: 'trending_up' },
    { key: 'REGULATION', label: 'Regulação', icon: 'gavel' },
  ];

  private allCards: FeedCard[] = [];
  filteredCards: FeedCard[] = [];

  ngOnInit(): void {
    this.carregar();
  }

  carregar(): void {
    this.isLoading = true;
    this.erro = false;
    this.intelligence.feed().subscribe({
      next: (items) => {
        this.allCards = (items ?? []).map((i) => this.toCard(i));
        this.applyFilter();
        this.isLoading = false;
      },
      error: () => {
        this.allCards = [];
        this.filteredCards = [];
        this.erro = true;
        this.isLoading = false;
      }
    });
  }

  /** Quantidade de itens do feed por filtro (exibida no chip). */
  contar(key: 'ALL' | IntelligenceType): number {
    return key === 'ALL' ? this.allCards.length : this.allCards.filter((c) => c.type === key).length;
  }

  private toCard(i: IntelligenceItem): FeedCard {
    const s = IMPACT_STYLES[i.impactLevel] ?? IMPACT_STYLES.INFORMATIONAL;
    return {
      id: i.id,
      slug: i.slug,
      type: i.type,
      typeLabel: TYPE_LABELS[i.type],
      impactLabel: s.label,
      impactIcon: s.icon,
      impactColor: s.color,
      impactBg: s.bg,
      title: i.title,
      summary: i.summary,
      sourceName: i.sourceName,
      publishedAt: i.publishedAt,
      aiGenerated: i.aiGenerated,
    };
  }

  setFilter(key: 'ALL' | IntelligenceType): void {
    this.activeFilter = key;
    this.applyFilter();
  }

  private applyFilter(): void {
    this.filteredCards = this.activeFilter === 'ALL'
      ? this.allCards.slice()
      : this.allCards.filter((c) => c.type === this.activeFilter);
  }

  open(slug: string): void {
    this.router.navigate(['/intelligence', slug]);
  }

  trackById(_: number, item: { id: string }): string { return item.id; }
  trackByKey(_: number, item: FilterChip): string { return item.key; }
}
