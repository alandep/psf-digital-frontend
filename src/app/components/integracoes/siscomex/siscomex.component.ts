import { Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Subscription } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { INTEGRACOES_SERVICE } from '../../../services/integracoes/integracoes-service.token';
import { IntegrationStatusItem } from '../../../services/integracoes/integracoes.types';
import { apiErrorMessage } from '../../../services/finance/finance-utils';
import { ProviderStatusCardComponent } from '../shared/provider-status-card.component';
import { QueryPanelComponent } from '../shared/query-panel.component';
import { CredenciaisDialogComponent } from '../shared/credenciais-dialog.component';

@Component({
  selector: 'app-siscomex',
  standalone: true,
  imports: [
    CommonModule, MatButtonModule, MatIconModule, MatProgressSpinnerModule,
    ProviderStatusCardComponent, QueryPanelComponent
  ],
  templateUrl: './siscomex.component.html',
  styleUrls: ['./siscomex.component.scss']
})
export class SiscomexComponent implements OnInit, OnDestroy {
  private readonly api = inject(INTEGRACOES_SERVICE);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly subs = new Subscription();

  status: IntegrationStatusItem | null = null;
  loading = true;
  testing = false;
  error = '';

  readonly queryDue = (n: string) => this.api.consultarDue(n);
  readonly queryLpco = (n: string) => this.api.consultarLpco(n);
  readonly queryModelo = (c: string) => this.api.consultarModeloLpco(c);

  ngOnInit(): void {
    this.load();
  }

  ngOnDestroy(): void {
    this.subs.unsubscribe();
  }

  load(): void {
    this.loading = true;
    this.error = '';
    this.subs.add(this.api.status().subscribe({
      next: (list) => {
        this.status = list.find((i) => i.provider === 'SISCOMEX') ?? null;
        this.loading = false;
      },
      error: (err) => {
        this.error = apiErrorMessage(err, 'Não foi possível carregar o status do Siscomex.');
        this.loading = false;
      }
    }));
  }

  test(): void {
    this.testing = true;
    this.subs.add(this.api.testar('siscomex').subscribe({
      next: (res) => {
        this.status = res;
        this.testing = false;
        this.snackBar.open(`${res.name}: ${res.statusLabel}`, 'OK', { duration: 4000 });
      },
      error: (err) => {
        this.testing = false;
        this.snackBar.open(apiErrorMessage(err, 'Falha ao testar a conexão.'), 'OK', { duration: 5000 });
      }
    }));
  }

  configure(): void {
    this.dialog.open(CredenciaisDialogComponent, { width: '520px', maxWidth: '95vw' })
      .afterClosed().subscribe((r) => { if (r) this.load(); });
  }
}
