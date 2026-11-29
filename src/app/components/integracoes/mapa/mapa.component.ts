import { Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Subscription } from 'rxjs';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { INTEGRACOES_SERVICE } from '../../../services/integracoes/integracoes-service.token';
import { IntegrationStatusItem, MapaModeloResult } from '../../../services/integracoes/integracoes.types';
import { normalizeModelos } from '../../../services/integracoes/integracoes-utils';
import { apiErrorMessage } from '../../../services/finance/finance-utils';
import { ProviderStatusCardComponent } from '../shared/provider-status-card.component';
import { QueryPanelComponent } from '../shared/query-panel.component';
import { JsonViewerComponent } from '../shared/json-viewer.component';

interface NaoIntegrado {
  nome: string;
  motivo: string;
  url: string;
}

@Component({
  selector: 'app-mapa',
  standalone: true,
  imports: [
    CommonModule, MatCardModule, MatButtonModule, MatIconModule, MatProgressSpinnerModule,
    ProviderStatusCardComponent, QueryPanelComponent, JsonViewerComponent
  ],
  templateUrl: './mapa.component.html',
  styleUrls: ['./mapa.component.scss']
})
export class MapaComponent implements OnInit, OnDestroy {
  private readonly api = inject(INTEGRACOES_SERVICE);
  private readonly snackBar = inject(MatSnackBar);
  private readonly subs = new Subscription();

  status: IntegrationStatusItem | null = null;
  loading = true;
  testing = false;
  error = '';

  modelos: MapaModeloResult[] = [];
  modelosLoading = false;
  modelosError = '';
  modelosLoaded = false;
  expanded: Record<string, boolean> = {};

  readonly queryLpco = (n: string) => this.api.mapaLpco(n);

  readonly naoIntegrados: NaoIntegrado[] = [
    {
      nome: 'SHIVA / ePhyto',
      motivo: 'Não há API pública genérica disponível e a integração depende de autorização governamental.',
      url: 'https://shiva.agro.gov.br/pub'
    },
    {
      nome: 'SIGVIG',
      motivo: 'Não há API pública genérica disponível e a integração depende de autorização governamental.',
      url: 'https://sistemasweb.agricultura.gov.br/pages/SIGVIG.html'
    }
  ];
  readonly sistemasUrl =
    'https://www.gov.br/agricultura/pt-br/assuntos/vigilancia-agropecuaria/tratamento-administrativo/sistemas';

  ngOnInit(): void {
    this.load();
    this.loadModelos();
  }

  ngOnDestroy(): void {
    this.subs.unsubscribe();
  }

  load(): void {
    this.loading = true;
    this.error = '';
    this.subs.add(this.api.status().subscribe({
      next: (list) => {
        this.status = list.find((i) => i.provider === 'MAPA') ?? null;
        this.loading = false;
      },
      error: (err) => {
        this.error = apiErrorMessage(err, 'Não foi possível carregar o status do MAPA.');
        this.loading = false;
      }
    }));
  }

  loadModelos(): void {
    this.modelosLoading = true;
    this.modelosError = '';
    this.subs.add(this.api.mapaModelos().subscribe({
      next: (res) => {
        this.modelos = normalizeModelos(res);
        this.modelosLoading = false;
        this.modelosLoaded = true;
      },
      error: (err) => {
        this.modelosError = apiErrorMessage(err, 'Não foi possível consultar os modelos de LPCO.');
        this.modelosLoading = false;
      }
    }));
  }

  test(): void {
    this.testing = true;
    this.subs.add(this.api.testar('mapa').subscribe({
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

  toggle(codigo: string): void {
    this.expanded[codigo] = !this.expanded[codigo];
  }
}
