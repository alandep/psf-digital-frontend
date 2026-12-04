import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatTabsModule } from '@angular/material/tabs';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatChipsModule } from '@angular/material/chips';
import { Observable } from 'rxjs';
import { PortosHttpService, portoErrorMessage } from '../../../../services/logistics/portos-http.service';
import { Indicador } from '../../../../../types/indicador';
import {
  PortoDetalhe,
  PortoEmbarque,
  PortoEmbarques,
  PortoIndicadoresOperacionais,
  PortoInsights,
  PortoRotaLogistica,
} from '../../../../../types/portos';

export interface PortoDetalheDialogData {
  portId: string;
  /** Permite ocultar "Editar" sem a permissão correspondente. */
  canEdit?: boolean;
}

/** Resultado do diálogo: o chamador abre o formulário de edição quando 'editar'. */
export type PortoDetalheResult = 'editar' | undefined;

type TabKey = 'indicadores' | 'rotas' | 'embarques' | 'insights';

interface TabState<T> {
  loading: boolean;
  error: string | null;
  data: T | null;
}

function emptyTab<T>(): TabState<T> {
  return { loading: false, error: null, data: null };
}

const CONGESTION_LABEL: Record<string, string> = {
  LOW: 'Baixo',
  MEDIUM: 'Médio',
  HIGH: 'Alto',
  CRITICAL: 'Crítico',
};

const DOC_LABEL: Record<string, string> = {
  DUE: 'DU-E',
  RE: 'RE',
  INVOICE: 'Invoice',
  PACKING_LIST: 'Packing List',
  BL: 'BL',
  CERTIFICADO: 'Certificado',
};

const SHIPMENT_LABEL: Record<string, string> = {
  PLANEJADO: 'Planejado',
  EM_TRANSITO: 'Em trânsito',
  ENTREGUE: 'Entregue',
  CANCELADO: 'Cancelado',
};

@Component({
  selector: 'app-porto-detalhe',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [NgTemplateOutlet, MatDialogModule, MatTabsModule, MatButtonModule, MatIconModule, MatProgressBarModule, MatChipsModule],
  template: `
    <h2 mat-dialog-title>
      {{ detalhe()?.dadosGerais?.name || 'Detalhes do Porto' }}
      @if (detalhe()?.dadosGerais?.unLocode; as code) { <span class="code">{{ code }}</span> }
    </h2>
    <mat-dialog-content class="content">
      @if (loading()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
      @if (error()) {
        <div class="error" role="alert">
          {{ error() }}
          <button mat-button (click)="carregar()">Tentar novamente</button>
        </div>
      }
      @if (detalhe(); as d) {
        <mat-tab-group animationDuration="0ms" (selectedIndexChange)="onTab($event)">
          <mat-tab label="Dados Gerais">
            <dl class="grid">
              <div><dt>Nome</dt><dd>{{ d.dadosGerais.name }}</dd></div>
              <div><dt>UN/LOCODE</dt><dd>{{ d.dadosGerais.unLocode }}</dd></div>
              <div><dt>País</dt><dd>{{ d.dadosGerais.country }}</dd></div>
              <div><dt>Cidade</dt><dd>{{ txt(d.dadosGerais.city) }}</dd></div>
              <div><dt>Latitude</dt><dd>{{ num(d.dadosGerais.latitude, 6) }}</dd></div>
              <div><dt>Longitude</dt><dd>{{ num(d.dadosGerais.longitude, 6) }}</dd></div>
              <div><dt>Tipo</dt><dd>{{ d.dadosGerais.portType }}</dd></div>
              <div><dt>Status operacional</dt><dd>{{ d.dadosGerais.operationalStatus }}</dd></div>
              <div><dt>Operador</dt><dd>{{ txt(d.dadosGerais.operator) }}</dd></div>
              <div><dt>Capacidade anual</dt><dd>{{ num(d.dadosGerais.annualCapacity) }}</dd></div>
              <div><dt>Horário de operação</dt><dd>{{ txt(d.dadosGerais.operatingHours) }}</dd></div>
              <div><dt>Última atualização</dt><dd>{{ dataHora(d.dadosGerais.lastUpdated) }}</dd></div>
            </dl>
          </mat-tab>

          <mat-tab label="Infraestrutura">
            <dl class="grid">
              <div><dt>Berços</dt><dd>{{ num(d.infraestrutura.berthCount) }}</dd></div>
              <div><dt>Calado máximo (m)</dt><dd>{{ num(d.infraestrutura.maxDraft) }}</dd></div>
              <div><dt>Capacidade de armazenagem</dt><dd>{{ num(d.infraestrutura.storageCapacity) }}</dd></div>
              <div><dt>Silos</dt><dd>{{ num(d.infraestrutura.siloCount) }}</dd></div>
              <div><dt>Armazéns</dt><dd>{{ num(d.infraestrutura.warehouseCount) }}</dd></div>
              <div><dt>Pátio de contêineres</dt><dd>{{ num(d.infraestrutura.containerYardCapacity) }}</dd></div>
              <div><dt>Capacidade de movimentação diária</dt><dd>{{ num(d.infraestrutura.dailyMovementCapacity) }}</dd></div>
            </dl>
            <h4>Equipamentos</h4>
            @if (d.infraestrutura.equipment.length) {
              <mat-chip-set>@for (e of d.infraestrutura.equipment; track e) { <mat-chip>{{ e }}</mat-chip> }</mat-chip-set>
            } @else { <p class="muted">Não informado</p> }
            <h4>Modais suportados</h4>
            @if (d.infraestrutura.supportedModals.length) {
              <mat-chip-set>@for (e of d.infraestrutura.supportedModals; track e) { <mat-chip>{{ e }}</mat-chip> }</mat-chip-set>
            } @else { <p class="muted">Não informado</p> }
            <h4>Serviços aduaneiros</h4>
            @if (d.infraestrutura.customsServices.length) {
              <mat-chip-set>@for (e of d.infraestrutura.customsServices; track e) { <mat-chip>{{ e }}</mat-chip> }</mat-chip-set>
            } @else { <p class="muted">Não informado</p> }
          </mat-tab>

          <mat-tab label="Indicadores Operacionais">
            @if (indicadores().loading) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
            @if (indicadores().error; as e) { <div class="error" role="alert">{{ e }} <button mat-button (click)="load('indicadores', true)">Tentar novamente</button></div> }
            @if (indicadores().data; as i) {
              <dl class="grid">
                <div><dt>Nível de congestionamento</dt><dd>{{ ind(i.congestionLevel, congestao) }}</dd></div>
                <div><dt>Espera média (dias)</dt><dd>{{ ind(i.avgWaitTime, numero) }}</dd></div>
                <div><dt>Tempo médio de atracação (dias)</dt><dd>{{ ind(i.avgBerthingTime, numero) }}</dd></div>
                <div><dt>Tempo médio de liberação (dias)</dt><dd>{{ ind(i.avgClearanceTime, numero) }}</dd></div>
                <div><dt>Ocupação atual</dt><dd>{{ ind(i.currentOccupancy, percentual) }}</dd></div>
                <div><dt>Movimentação diária (embarques/dia)</dt><dd>{{ ind(i.dailyMovement, numero) }}</dd></div>
                <div><dt>Amostra (embarques)</dt><dd>{{ i.sampleSize }}</dd></div>
                <div><dt>Atualizado em</dt><dd>{{ dataHora(i.lastUpdated) }}</dd></div>
              </dl>
              @for (m of motivos(i); track m) { <p class="muted">{{ m }}</p> }
            }
          </mat-tab>

          <mat-tab label="Rotas Logísticas">
            @if (rotas().loading) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
            @if (rotas().error; as e) { <div class="error" role="alert">{{ e }} <button mat-button (click)="load('rotas', true)">Tentar novamente</button></div> }
            @if (rotas().data; as lista) {
              @if (lista.length === 0) { <p class="muted">Nenhuma rota com embarques para este porto.</p> }
              @else {
                <table class="tbl">
                  <thead><tr><th>Origem</th><th>Destino</th><th>Embarques</th><th>Tempo médio (dias)</th><th>Custo médio</th></tr></thead>
                  <tbody>
                    @for (r of lista; track r.id) {
                      <tr>
                        <td>{{ r.origin }}</td><td>{{ r.destination }}</td><td>{{ r.shipmentCount }}</td>
                        <td>{{ ind(r.avgTime, numero) }}</td><td>{{ ind(r.avgCost, moeda) }}</td>
                      </tr>
                    }
                  </tbody>
                </table>
              }
            }
          </mat-tab>

          <mat-tab label="Embarques">
            @if (embarques().loading) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
            @if (embarques().error; as e) { <div class="error" role="alert">{{ e }} <button mat-button (click)="load('embarques', true)">Tentar novamente</button></div> }
            @if (embarques().data; as eb) {
              <h4>Embarques ativos</h4>
              @if (eb.ativos.length === 0) { <p class="muted">Nenhum embarque ativo.</p> }
              @for (s of eb.ativos; track s.id) { <ng-container *ngTemplateOutlet="cartao; context: { $implicit: s }"></ng-container> }
              <h4>Entregues recentemente</h4>
              @if (eb.entreguesRecentes.length === 0) { <p class="muted">Nenhum embarque entregue recentemente.</p> }
              @for (s of eb.entreguesRecentes; track s.id) { <ng-container *ngTemplateOutlet="cartao; context: { $implicit: s }"></ng-container> }
            }
          </mat-tab>

          <mat-tab label="IA &amp; Insights">
            @if (insights().loading) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
            @if (insights().error; as e) { <div class="error" role="alert">{{ e }} <button mat-button (click)="load('insights', true)">Tentar novamente</button></div> }
            @if (insights().data; as ins) {
              <section>
                <h4>Indicadores calculados</h4>
                <dl class="grid">
                  <div><dt>Score logístico</dt><dd>{{ ind(ins.logisticsScore, numero) }}</dd></div>
                </dl>
                @if (ins.logisticsScore.semDados && ins.logisticsScore.motivo) { <p class="muted">{{ ins.logisticsScore.motivo }}</p> }
                <h5>Alertas</h5>
                @if (ins.alerts.length === 0) { <p class="muted">Nenhum alerta.</p> }
                @for (a of ins.alerts; track $index) {
                  <div class="alert sev-{{ a.severity }}"><strong>{{ congestao(a.severity) }}</strong> {{ a.message }}
                    <span class="muted"> ({{ dataHora(a.detectedAt) }})</span></div>
                }
                <h5>Ranking de portos</h5>
                @if (ins.portRanking.length === 0) { <p class="muted">Sem ranking disponível.</p> }
                @else {
                  <table class="tbl">
                    <thead><tr><th>#</th><th>Porto</th><th>Score</th><th>Congestionamento</th></tr></thead>
                    <tbody>
                      @for (r of ins.portRanking; track r.portId) {
                        <tr [class.self]="r.portId === data.portId">
                          <td>{{ r.position }}</td><td>{{ r.portName }}</td>
                          <td>{{ ind(r.logisticsScore, numero) }}</td><td>{{ ind(r.congestionLevel, congestao) }}</td>
                        </tr>
                      }
                    </tbody>
                  </table>
                }
              </section>
              <section class="ai">
                <h4><mat-icon>auto_awesome</mat-icon> Resumo executivo <span class="badge">Gerado por IA</span></h4>
                @if (ins.executiveSummary) {
                  <p class="summary">{{ ins.executiveSummary }}</p>
                  <p class="muted">
                    @if (ins.model) { Modelo: {{ ins.model }}. }
                    @if (ins.generatedAt) { Gerado em {{ dataHora(ins.generatedAt) }}. }
                    @if (ins.cached) { Resultado em cache. }
                  </p>
                } @else { <p class="muted">Resumo ainda não gerado.</p> }
                @if (ins.aiNotice) { <p class="notice" role="status">{{ ins.aiNotice }}</p> }
                @if (aiNotice(); as n) { <p class="notice" role="status">{{ n }}</p> }
                <button mat-stroked-button color="primary" [disabled]="gerando()" (click)="gerar()">
                  <mat-icon>auto_awesome</mat-icon>
                  {{ ins.executiveSummary ? 'Gerar novamente' : 'Gerar resumo com IA' }}
                </button>
              </section>
            }
          </mat-tab>
        </mat-tab-group>
      }

      <ng-template #cartao let-s>
        <div class="card">
          <div class="card-head">
            <button type="button" class="link" (click)="abrirEmbarque(s)">{{ s.shipmentNumber }}</button>
            <span class="badge">{{ statusEmbarque(s) }}</span>
            <span class="badge">{{ s.trackingStatus }}</span>
          </div>
          <div class="muted">
            Booking: {{ txt(s.bookingNumber) }} · Navio: {{ txt(s.vesselName) }} ·
            Contêineres: {{ s.containerNumbers.length ? s.containerNumbers.join(', ') : 'Não informado' }}
          </div>
          <div class="muted">ETD: {{ dataCurta(s.etd) }} · ETA: {{ dataCurta(s.eta) }} · ATA: {{ dataCurta(s.ata) }}</div>
          @if (s.documentos.length) {
            <div class="docs">
              @for (doc of s.documentos; track $index) {
                <span class="doc"><strong>{{ docLabel(doc.kind) }}</strong> {{ txt(doc.number) }} · {{ txt(doc.status) }}</span>
              }
            </div>
          }
        </div>
      </ng-template>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      @if (data.canEdit !== false && detalhe()) {
        <button mat-button (click)="ref.close('editar')"><mat-icon>edit</mat-icon> Editar</button>
      }
      <button mat-flat-button color="primary" mat-dialog-close>Fechar</button>
    </mat-dialog-actions>
  `,
  styles: [`
    .code { margin-left: 8px; font-size: 14px; color: #64748b; font-weight: 400; }
    .content { min-width: min(880px, 90vw); min-height: 360px; }
    .grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 16px; margin: 16px 0; }
    @media (max-width: 900px) { .grid { grid-template-columns: repeat(2, 1fr); } }
    @media (max-width: 600px) { .grid { grid-template-columns: 1fr; } }
    dt { font-size: 12px; color: #64748b; }
    dd { margin: 2px 0 0; font-weight: 500; }
    h4, h5 { margin: 16px 0 8px; }
    .muted { color: #64748b; font-size: 13px; margin: 4px 0; }
    .error { background: #fef2f2; color: #991b1b; padding: 8px 12px; border-radius: 6px; margin: 8px 0; }
    .tbl { width: 100%; border-collapse: collapse; margin-top: 8px; }
    .tbl th, .tbl td { text-align: left; padding: 6px 8px; border-bottom: 1px solid #e2e8f0; }
    .tbl tr.self td { font-weight: 600; background: #f1f5f9; }
    .card { border: 1px solid #e2e8f0; border-radius: 8px; padding: 10px 12px; margin: 8px 0; }
    .card-head { display: flex; gap: 8px; align-items: center; margin-bottom: 4px; }
    .link { color: #1d4ed8; font-weight: 600; cursor: pointer; text-decoration: underline; background: none; border: 0; padding: 0; font: inherit; }
    .badge { font-size: 12px; background: #e0e7ff; color: #3730a3; border-radius: 10px; padding: 2px 8px; }
    .docs { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 6px; }
    .doc { font-size: 12px; background: #f1f5f9; border-radius: 6px; padding: 2px 8px; }
    .alert { padding: 6px 10px; border-radius: 6px; margin: 4px 0; background: #fff7ed; }
    .alert.sev-HIGH, .alert.sev-CRITICAL { background: #fef2f2; }
    .ai { margin-top: 20px; padding: 12px; border: 1px dashed #818cf8; border-radius: 8px; background: #f5f3ff; }
    .ai h4 { display: flex; align-items: center; gap: 6px; margin-top: 0; }
    .summary { white-space: pre-line; }
    .notice { color: #92400e; background: #fffbeb; padding: 6px 10px; border-radius: 6px; }
  `],
})
export class PortoDetalheComponent implements OnInit {
  readonly data = inject<PortoDetalheDialogData>(MAT_DIALOG_DATA);
  readonly ref = inject<MatDialogRef<PortoDetalheComponent, PortoDetalheResult>>(MatDialogRef);
  private readonly svc = inject(PortosHttpService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly detalhe = signal<PortoDetalhe | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);

  readonly indicadores = signal<TabState<PortoIndicadoresOperacionais>>(emptyTab());
  readonly rotas = signal<TabState<PortoRotaLogistica[]>>(emptyTab());
  readonly embarques = signal<TabState<PortoEmbarques>>(emptyTab());
  readonly insights = signal<TabState<PortoInsights>>(emptyTab());
  readonly gerando = signal(false);
  readonly aiNotice = signal<string | null>(null);

  private readonly tabs: (TabKey | null)[] = [null, null, 'indicadores', 'rotas', 'embarques', 'insights'];

  readonly congestao = (v: string | null | undefined): string => (v ? CONGESTION_LABEL[v] ?? v : '');
  readonly numero = (v: number): string => v.toLocaleString('pt-BR', { maximumFractionDigits: 2 });
  /** Ocupação chega como razão 0..1 e é exibida em %. */
  readonly percentual = (v: number): string =>
    `${(v * 100).toLocaleString('pt-BR', { maximumFractionDigits: 1 })}%`;
  readonly moeda = (v: number): string => v.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' });

  ngOnInit(): void {
    this.carregar();
  }

  carregar(): void {
    this.loading.set(true);
    this.error.set(null);
    this.svc.obter(this.data.portId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => { this.detalhe.set(d); this.loading.set(false); },
      error: (e) => {
        this.error.set(portoErrorMessage(e, 'Não foi possível carregar o porto.'));
        this.loading.set(false);
      },
    });
  }

  onTab(index: number): void {
    const key = this.tabs[index];
    if (key) this.load(key, false);
  }

  /** Carrega a aba sob demanda; `force` refaz após erro. */
  load(key: TabKey, force: boolean): void {
    const sig = this.stateOf(key);
    const cur = sig.signal();
    if (cur.loading || (!force && (cur.data || cur.error))) return;
    sig.signal.set({ loading: true, error: null, data: null } as never);
    const obs = this.requestOf(key);
    obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => sig.signal.set({ loading: false, error: null, data: d } as never),
      error: (e) => sig.signal.set({
        loading: false,
        error: portoErrorMessage(e, 'Não foi possível carregar esta aba.'),
        data: null,
      } as never),
    });
  }

  private stateOf(key: TabKey): { signal: { (): TabState<unknown>; set(v: never): void } } {
    return { signal: this[key] as never };
  }

  private requestOf(key: TabKey): Observable<unknown> {
    const id = this.data.portId;
    switch (key) {
      case 'indicadores': return this.svc.indicadores(id);
      case 'rotas': return this.svc.rotas(id);
      case 'embarques': return this.svc.embarques(id);
      default: return this.svc.insights(id);
    }
  }

  gerar(): void {
    this.gerando.set(true);
    this.aiNotice.set(null);
    this.svc.gerarInsights(this.data.portId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (ins) => {
        this.insights.set({ loading: false, error: null, data: ins });
        this.gerando.set(false);
      },
      error: (e) => {
        this.aiNotice.set(portoErrorMessage(e, 'IA indisponível no momento. Tente novamente mais tarde.'));
        this.gerando.set(false);
      },
    });
  }

  abrirEmbarque(s: PortoEmbarque): void {
    this.ref.close();
    void this.router.navigate(['/logistica/embarque', s.id]);
  }

  // --- formatação ---

  /** Valor do Indicador ou "Sem dados" (o motivo é listado abaixo do bloco). */
  ind<T>(i: Indicador<T> | null | undefined, fmt: (v: T) => string): string {
    if (!i || i.semDados || i.valor === null || i.valor === undefined) return 'Sem dados';
    return fmt(i.valor);
  }

  motivos(i: PortoIndicadoresOperacionais): string[] {
    const campos: [string, Indicador<unknown>][] = [
      ['Congestionamento', i.congestionLevel], ['Espera média', i.avgWaitTime],
      ['Tempo de atracação', i.avgBerthingTime], ['Tempo de liberação', i.avgClearanceTime],
      ['Ocupação', i.currentOccupancy], ['Movimentação diária', i.dailyMovement],
    ];
    return campos.filter(([, v]) => v.semDados && v.motivo).map(([n, v]) => `${n}: sem dados. ${v.motivo}`);
  }

  txt(v: string | null | undefined): string { return v && v.trim() ? v : 'Não informado'; }

  num(v: number | null | undefined, max = 2): string {
    return v === null || v === undefined ? 'Não informado' : v.toLocaleString('pt-BR', { maximumFractionDigits: max });
  }

  dataHora(iso: string | null | undefined): string {
    if (!iso) return 'Não informado';
    const d = new Date(iso);
    return isNaN(d.getTime()) ? iso : d.toLocaleString('pt-BR');
  }

  dataCurta(iso: string | null | undefined): string {
    if (!iso) return 'Não informado';
    const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso);
    return m ? `${m[3]}/${m[2]}/${m[1]}` : iso;
  }

  docLabel(kind: string): string { return DOC_LABEL[kind] ?? kind; }
  statusEmbarque(s: PortoEmbarque): string { return SHIPMENT_LABEL[s.shipmentStatus] ?? s.shipmentStatus; }
}
