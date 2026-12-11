import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatIconModule } from '@angular/material/icon';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { PublicBillingService } from '../../../services/public-billing/public-billing.service';
import { ApiPlan } from '../../../../types/billing-api';
import { DemoDialogComponent } from '../demo-dialog/demo-dialog.component';
import { PublicHeaderComponent } from '../../public/public-header/public-header.component';
import { PublicFooterComponent } from '../../public/public-footer/public-footer.component';

@Component({
  selector: 'app-landing',
  standalone: true,
  imports: [CommonModule, RouterModule, MatIconModule, MatDialogModule, PublicHeaderComponent, PublicFooterComponent],
  templateUrl: './landing.component.html',
  styleUrls: ['./landing.component.scss'],
})
export class LandingComponent {
  private dialog = inject(MatDialog);
  private billing = inject(PublicBillingService);

  /** Planos self-service (sem Enterprise), vindos da API pública. */
  plans: ApiPlan[] = [];

  readonly modules = [
    { icon: 'gavel', nome: 'Contratos', desc: 'Contratos de venda e modelos com texto e risco avaliados por IA.' },
    { icon: 'flight_takeoff', nome: 'Exportações', desc: 'Do pedido ao embarque, com pendências e conformidade calculadas.' },
    { icon: 'description', nome: 'Documentos', desc: 'DU-E, Invoice, Packing List, BL e certificados validados.' },
    { icon: 'local_shipping', nome: 'Logística', desc: 'Embarques, portos, navios, containers e transportadoras.' },
    { icon: 'account_balance', nome: 'Financeiro', desc: 'Câmbio, recebimentos, trade finance e hedge cambial.' },
    { icon: 'verified_user', nome: 'Compliance', desc: 'Licenças, regulamentações, due diligence e sanções.' },
    { icon: 'auto_awesome', nome: 'IA', desc: 'Preenchimento por OCR, classificação NCM e assistente do EIP.' },
    { icon: 'insights', nome: 'BI', desc: 'Dashboards gerados por IA, relatórios e Data Explorer.' },
  ];

  constructor() {
    this.billing
      .getPlans()
      .pipe(takeUntilDestroyed())
      .subscribe({
        next: (plans) => (this.plans = plans.filter((p) => p.code !== 'ENTERPRISE')),
        error: () => (this.plans = []),
      });
  }

  openDemo(): void {
    this.dialog.open(DemoDialogComponent, {
      width: '640px',
      maxWidth: '95vw',
      panelClass: 'eip-dialog',
      backdropClass: 'eip-backdrop',
      autoFocus: 'first-tabbable',
      data: { origem: 'SITE' },
    });
  }
}
