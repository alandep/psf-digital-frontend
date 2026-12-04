import { ChangeDetectionStrategy, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';

import { LogisticsHttpService } from '../../../../services/logistics/logistics-http.service';
import { EmbarqueIaAutomacao, IaResumo } from '../../../../../types/embarque';
import { TAB_STYLES, formatarDataHora, formatarMoeda } from './embarque-tab.shared';

@Component({
  selector: 'app-embarque-ia-tab',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, MatIconModule, MatProgressSpinnerModule],
  styles: [TAB_STYLES, `
    .ia-box { border-left: 4px solid #5e35b1; background: #f6f2fb; }
    .ia-box .sugestoes { margin: 8px 0 0; padding-left: 20px; }
  `],
  template: `
    <h3 class="tab-title"><mat-icon>psychology</mat-icon> Inteligência Artificial Aplicada</h3>

    @if (!embarqueId()) {
      <div class="aviso-salvar"><mat-icon>info</mat-icon> Salve o embarque para habilitar</div>
    } @else {
      @if (carregando()) { <mat-spinner diameter="28"></mat-spinner> }
      @if (erro()) { <p class="erro" role="alert">{{ erro() }}</p> }

      @if (ia(); as d) {
        <p class="muted"><mat-icon style="vertical-align:middle;font-size:18px;width:18px;height:18px">calculate</mat-icon>
          Indicadores calculados a partir do histórico (somente leitura)</p>
        @if (d.semDados) {
          <div class="aviso-salvar" role="status">
            Sem dados — {{ d.motivo || 'Histórico insuficiente' }} (amostra {{ d.tamanhoAmostra ?? 0 }})
          </div>
        }
        <div class="cards-grid">
          <div class="card">
            <div class="label">Sugestão de rota</div>
            <div class="value">{{ d.sugestaoRota || semValor(d) }}</div>
          </div>
          <div class="card">
            <div class="label">Porto sugerido</div>
            <div class="value">{{ d.portoSugerido || semValor(d) }}</div>
          </div>
          <div class="card">
            <div class="label">ETA predito</div>
            <div class="value">{{ d.etaPredito ? data(d.etaPredito) : semValor(d) }}</div>
          </div>
          <div class="card">
            <div class="label">Score de risco</div>
            <div class="value">{{ d.delayRiskScore != null ? d.delayRiskScore + '%' : semValor(d) }}</div>
          </div>
          <div class="card">
            <div class="label">Economia estimada</div>
            <div class="value">{{ d.economiaEstimada != null ? moeda(d.economiaEstimada) : semValor(d) }}</div>
          </div>
          <div class="card">
            <div class="label">Melhor transportadora</div>
            <div class="value">{{ d.melhorTransportadora || semValor(d) }}</div>
          </div>
        </div>
      }

      <div class="actions" style="margin-top:16px">
        <button mat-raised-button color="primary" type="button" (click)="gerarResumo()"
                [disabled]="somenteLeitura() || gerando()">
          <mat-icon>auto_awesome</mat-icon> Gerar resumo com IA
        </button>
        @if (gerando()) { <mat-spinner diameter="20"></mat-spinner> }
      </div>
      @if (erroResumo()) { <p class="warn" role="alert">{{ erroResumo() }}</p> }

      @if (resumo(); as r) {
        <div class="card ia-box" style="margin-top:12px">
          <span class="badge ai">Gerado por IA</span>
          @if (r.summary) { <p>{{ r.summary }}</p> }
          @if (r.suggestions.length) {
            <ul class="sugestoes">@for (s of r.suggestions; track s) { <li>{{ s }}</li> }</ul>
          }
          @if (r.aiNotice) { <p class="muted">{{ r.aiNotice }}</p> }
          <p class="muted">
            @if (r.model) { Modelo: {{ r.model }} · }
            @if (r.generatedAt) { Gerado em {{ dt(r.generatedAt) }} }
            @if (r.cached) { · (resultado em cache) }
          </p>
        </div>
      }
    }
  `
})
export class EmbarqueIaTabComponent {
  readonly embarqueId = input<string | null>(null);
  readonly somenteLeitura = input(false);

  private readonly api = inject(LogisticsHttpService);

  readonly ia = signal<EmbarqueIaAutomacao | null>(null);
  readonly carregando = signal(false);
  readonly erro = signal('');
  readonly resumo = signal<IaResumo | null>(null);
  readonly gerando = signal(false);
  readonly erroResumo = signal('');

  readonly dt = formatarDataHora;
  readonly moeda = formatarMoeda;

  constructor() {
    effect(() => {
      const id = this.embarqueId();
      untracked(() => {
        this.resumo.set(null);
        this.erroResumo.set('');
        if (id) this.carregar(id); else this.ia.set(null);
      });
    });
  }

  semValor(d: EmbarqueIaAutomacao): string { return d.semDados ? '—' : 'Sem dados'; }

  data(iso: string): string {
    const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso);
    return m ? `${m[3]}/${m[2]}/${m[1]}` : iso;
  }

  private carregar(id: string): void {
    this.carregando.set(true);
    this.erro.set('');
    this.api.getIa(id).subscribe({
      next: (d) => { this.ia.set(d); this.carregando.set(false); },
      error: (e: Error) => { this.erro.set(e.message); this.carregando.set(false); }
    });
  }

  gerarResumo(): void {
    const id = this.embarqueId();
    if (!id) return;
    this.gerando.set(true);
    this.erroResumo.set('');
    this.api.gerarResumoIa(id).subscribe({
      next: (r) => {
        this.resumo.set(r);
        if (r.iaAutomacao) this.ia.set(r.iaAutomacao);
        this.gerando.set(false);
      },
      error: (e: Error & { status?: number }) => {
        // Os indicadores calculados permanecem na tela.
        if (e.status === 429) {
          this.erroResumo.set('Franquia de IA esgotada. Os indicadores calculados continuam disponíveis.');
        } else if (e.status === 503 || e.status === 502 || e.status === 504 || e.status === 0) {
          this.erroResumo.set('IA indisponível no momento. Os indicadores calculados continuam disponíveis.');
        } else {
          this.erroResumo.set(e.message + ' Os indicadores calculados continuam disponíveis.');
        }
        this.gerando.set(false);
      }
    });
  }
}
