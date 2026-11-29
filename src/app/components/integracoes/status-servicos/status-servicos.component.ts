import { Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { INTEGRACOES_SERVICE } from '../../../services/integracoes/integracoes-service.token';
import {
  IntegrationProvider,
  IntegrationStatusItem,
  ProviderPath,
  PtaxCotacao
} from '../../../services/integracoes/integracoes.types';
import { PTAX_DISCLAIMER, todayIso } from '../../../services/integracoes/integracoes-utils';
import { apiErrorMessage } from '../../../services/finance/finance-utils';
import { ProviderStatusCardComponent } from '../shared/provider-status-card.component';
import { CredenciaisDialogComponent } from '../shared/credenciais-dialog.component';

@Component({
  selector: 'app-status-servicos',
  standalone: true,
  imports: [
    CommonModule, FormsModule, MatButtonModule, MatIconModule, MatFormFieldModule,
    MatInputModule, MatProgressSpinnerModule, ProviderStatusCardComponent
  ],
  templateUrl: './status-servicos.component.html',
  styleUrls: ['./status-servicos.component.scss']
})
export class StatusServicosComponent implements OnInit, OnDestroy {
  private readonly api = inject(INTEGRACOES_SERVICE);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly subs = new Subscription();

  items: IntegrationStatusItem[] = [];
  loading = true;
  refreshing = false;
  error = '';
  testing: Record<string, boolean> = {};

  readonly ptaxDisclaimer = PTAX_DISCLAIMER;
  ptaxMoeda = 'USD';
  ptaxData = todayIso();
  ptaxLoading = false;
  ptaxError = '';
  ptax: PtaxCotacao | null = null;

  ngOnInit(): void {
    this.load();
  }

  ngOnDestroy(): void {
    this.subs.unsubscribe();
  }

  item(provider: IntegrationProvider): IntegrationStatusItem | undefined {
    return this.items.find((i) => i.provider === provider);
  }

  load(): void {
    this.loading = true;
    this.error = '';
    this.subs.add(this.api.status().subscribe({
      next: (list) => { this.items = list; this.loading = false; },
      error: (err) => {
        this.error = apiErrorMessage(err, 'Não foi possível carregar o status das integrações.');
        this.loading = false;
      }
    }));
  }

  refreshAll(): void {
    this.refreshing = true;
    this.subs.add(this.api.atualizarStatus().subscribe({
      next: (list) => { this.items = list; this.refreshing = false; this.error = ''; },
      error: (err) => {
        this.refreshing = false;
        this.snackBar.open(apiErrorMessage(err, 'Falha ao atualizar o status.'), 'OK', { duration: 5000 });
      }
    }));
  }

  test(provider: IntegrationProvider): void {
    const path = provider.toLowerCase() as ProviderPath;
    this.testing[provider] = true;
    this.subs.add(this.api.testar(path).subscribe({
      next: (res) => {
        this.items = this.items.some((i) => i.provider === provider)
          ? this.items.map((i) => (i.provider === provider ? res : i))
          : [...this.items, res];
        this.testing[provider] = false;
        this.snackBar.open(`${res.name}: ${res.statusLabel}`, 'OK', { duration: 4000 });
      },
      error: (err) => {
        this.testing[provider] = false;
        this.snackBar.open(apiErrorMessage(err, 'Falha ao testar a conexão.'), 'OK', { duration: 5000 });
      }
    }));
  }

  configure(): void {
    this.dialog.open(CredenciaisDialogComponent, { width: '520px', maxWidth: '95vw' })
      .afterClosed().subscribe((r) => { if (r) this.load(); });
  }

  consultarPtax(): void {
    const moeda = this.ptaxMoeda.trim().toUpperCase();
    if (!moeda || !this.ptaxData || this.ptaxLoading) return;
    this.ptaxLoading = true;
    this.ptaxError = '';
    this.ptax = null;
    this.subs.add(this.api.ptaxCotacao(moeda, this.ptaxData).subscribe({
      next: (r) => { this.ptax = r; this.ptaxLoading = false; },
      error: (err) => {
        this.ptaxError = apiErrorMessage(err, 'Não foi possível consultar a cotação PTAX.');
        this.ptaxLoading = false;
      }
    }));
  }
}
