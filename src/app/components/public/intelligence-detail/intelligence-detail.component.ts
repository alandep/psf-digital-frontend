import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, RouterModule } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { forkJoin, of, switchMap } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { PublicHeaderComponent } from '../public-header/public-header.component';
import { PublicFooterComponent } from '../public-footer/public-footer.component';
import { PublicSiteService } from '../../../services/public-site/public-site.service';
import {
  IntelligenceItem, IntelligenceType, IMPACT_STYLES, TYPE_LABELS, ImpactStyle,
} from '../../../../types/intelligence';

const ICONE_TIPO: Record<IntelligenceType, string> = {
  FX: 'currency_exchange',
  ALERT: 'warning_amber',
  NEWS: 'newspaper',
  OPPORTUNITY: 'trending_up',
  REGULATION: 'gavel',
} as Record<IntelligenceType, string>;

@Component({
  selector: 'app-intelligence-detail',
  standalone: true,
  imports: [CommonModule, RouterModule, MatIconModule, MatProgressSpinnerModule, PublicHeaderComponent, PublicFooterComponent],
  templateUrl: './intelligence-detail.component.html',
  styleUrls: ['./intelligence-detail.component.scss'],
})
export class IntelligenceDetailComponent implements OnInit {
  private route = inject(ActivatedRoute);
  private intelligence = inject(PublicSiteService);

  isLoading = true;
  item: IntelligenceItem | null = null;
  typeLabel = '';
  tipoIcone = 'insights';
  impact: ImpactStyle | null = null;
  /** Outros itens publicados do feed (até 3), para continuar a leitura. */
  relacionados: { id: string; slug: string; title: string; typeLabel: string }[] = [];

  ngOnInit(): void {
    this.route.paramMap
      .pipe(switchMap((p) => {
        this.isLoading = true;
        const slug = p.get('slug') ?? '';
        return forkJoin({
          item: this.intelligence.item(slug).pipe(catchError(() => of(null))),
          feed: this.intelligence.feed().pipe(catchError(() => of([] as IntelligenceItem[]))),
        });
      }))
      .subscribe(({ item, feed }) => {
        this.item = item;
        if (item) {
          this.typeLabel = TYPE_LABELS[item.type] ?? item.type;
          this.tipoIcone = ICONE_TIPO[item.type] ?? 'insights';
          this.impact = IMPACT_STYLES[item.impactLevel] ?? null;
        }
        this.relacionados = feed
          .filter((f) => f.slug && f.slug !== item?.slug)
          .slice(0, 3)
          .map((f) => ({ id: f.id, slug: f.slug, title: f.title, typeLabel: TYPE_LABELS[f.type] ?? f.type }));
        this.isLoading = false;
      });
  }

  /** Código ISO-2 (ex.: CN) para o nome do país em português; outros valores aparecem como vieram. */
  nomePais(codigo: string): string {
    if (!/^[A-Za-z]{2}$/.test(codigo)) return codigo;
    try {
      return new Intl.DisplayNames(['pt-BR'], { type: 'region' }).of(codigo.toUpperCase()) ?? codigo;
    } catch {
      return codigo;
    }
  }

  trackById(_: number, r: { id: string }): string { return r.id; }
}
