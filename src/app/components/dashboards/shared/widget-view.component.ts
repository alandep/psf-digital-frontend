import { ChangeDetectionStrategy, Component, Input, computed, signal } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TIPO_WIDGET_ICONE, TipoWidget, WidgetDado, formatarValor } from '../../../../types/dashboards';

const CORES = ['#1565c0', '#2e7d32', '#ef6c00', '#6a1b9a', '#c62828', '#00838f', '#5d4037', '#455a64'];

/** Renderiza um widget com dados reais do BFF (KPI, linha, barras, pizza, tabela ou mapa por país) ou Sem_Dados. */
@Component({
  selector: 'app-widget-view',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatIconModule, MatProgressSpinnerModule, MatTooltipModule],
  template: `
    <div class="wv">
      <div class="wv-head"><mat-icon>{{ icone() }}</mat-icon><span class="wv-title">{{ titulo }}</span></div>
      @if (carregando) {
        <div class="wv-center"><mat-progress-spinner mode="indeterminate" diameter="28"></mat-progress-spinner></div>
      } @else if (!dadoS() || dadoS()!.valor === null) {
        <div class="wv-center wv-sem"><mat-icon>info</mat-icon><span>{{ dadoS()?.semDados ?? 'Sem dados' }}</span></div>
      } @else {
        @let d = dadoS()!;
        @switch (tipoS()) {
          @case ('KPI') {
            <div class="wv-kpi">{{ fmt(d.valor) }}</div>
            @if (d.variacaoPercentual !== null) {
              <div class="wv-var" [class.neg]="d.variacaoPercentual < 0">{{ d.variacaoPercentual > 0 ? '+' : '' }}{{ d.variacaoPercentual }}% vs período anterior</div>
            }
          }
          @case ('GRAFICO_LINHA') {
            @if (d.serie.length > 1) {
              <svg viewBox="0 0 300 120" class="wv-svg" preserveAspectRatio="none"><polyline [attr.points]="linha()" fill="none" stroke="#1565c0" stroke-width="2.5"/></svg>
              <div class="wv-axis"><span>{{ d.serie[0].label }}</span><span>{{ d.serie[d.serie.length - 1].label }}</span></div>
            } @else { <div class="wv-kpi">{{ fmt(d.valor) }}</div> }
          }
          @case ('GRAFICO_PIZZA') {
            <div class="wv-pie-wrap"><div class="wv-pie" [style.background]="pizza()"></div>
              <ul class="wv-leg">@for (p of top(); track p.label; let i = $index) { <li><i [style.background]="cor(i)"></i>{{ p.label }} · {{ pct(p.valor) }}</li> }</ul></div>
          }
          @case ('TABELA') {
            <table class="wv-tab"><tbody>@for (p of serieOuTotal(); track p.label) { <tr><td>{{ p.label }}</td><td class="r">{{ fmt(p.valor) }}</td></tr> }</tbody></table>
          }
          @default {
            <div class="wv-bars">@for (p of top(); track p.label; let i = $index) {
              <div class="wv-bar" [matTooltip]="p.label + ': ' + fmt(p.valor)"><span class="lbl">{{ p.label }}</span>
                <span class="track"><span class="fill" [style.width.%]="largura(p.valor)" [style.background]="cor(i)"></span></span>
                <span class="val">{{ fmt(p.valor) }}</span></div>
            } @empty { <div class="wv-kpi">{{ fmt(d.valor) }}</div> }</div>
          }
        }
      }
    </div>`,
  styles: [`
    .wv { display: flex; flex-direction: column; height: 100%; min-height: 140px; }
    .wv-head { display: flex; align-items: center; gap: 6px; color: #455a64; font-weight: 600; font-size: 13px; mat-icon { font-size: 18px; width: 18px; height: 18px; color: #1565c0; } }
    .wv-title { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .wv-center { flex: 1; display: flex; align-items: center; justify-content: center; gap: 6px; }
    .wv-sem { color: #9e9e9e; font-size: 12px; text-align: center; }
    .wv-kpi { font-size: 28px; font-weight: 700; color: #263238; margin-top: 12px; }
    .wv-var { font-size: 12px; color: #2e7d32; &.neg { color: #c62828; } }
    .wv-svg { width: 100%; height: 110px; margin-top: 8px; }
    .wv-axis { display: flex; justify-content: space-between; font-size: 11px; color: #9e9e9e; }
    .wv-pie-wrap { display: flex; gap: 12px; align-items: center; margin-top: 8px; }
    .wv-pie { width: 96px; height: 96px; border-radius: 50%; flex: none; }
    .wv-leg { list-style: none; margin: 0; padding: 0; font-size: 12px; i { display: inline-block; width: 10px; height: 10px; border-radius: 2px; margin-right: 6px; } }
    .wv-tab { width: 100%; font-size: 12px; margin-top: 8px; border-collapse: collapse; td { padding: 3px 4px; border-bottom: 1px solid #eee; } .r { text-align: right; } }
    .wv-bars { display: flex; flex-direction: column; gap: 6px; margin-top: 10px; }
    .wv-bar { display: grid; grid-template-columns: 70px 1fr auto; gap: 6px; align-items: center; font-size: 12px;
      .lbl { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; } .track { background: #eceff1; border-radius: 4px; height: 10px; }
      .fill { display: block; height: 10px; border-radius: 4px; } .val { color: #546e7a; } }
  `],
})
export class WidgetViewComponent {
  @Input() titulo = '';
  @Input() unidade = '';
  @Input() carregando = false;
  @Input() set tipo(v: TipoWidget) { this.tipoS.set(v); }
  @Input() set dado(v: WidgetDado | null | undefined) { this.dadoS.set(v ?? null); }

  readonly tipoS = signal<TipoWidget>('KPI');
  readonly dadoS = signal<WidgetDado | null>(null);
  readonly icone = computed(() => TIPO_WIDGET_ICONE[this.tipoS()]);
  readonly top = computed(() => (this.dadoS()?.serie ?? []).slice().sort((a, b) => b.valor - a.valor).slice(0, 8));
  readonly serieOuTotal = computed(() => {
    const d = this.dadoS();
    return d && d.serie.length ? d.serie : d ? [{ label: 'Total', valor: d.valor ?? 0 }] : [];
  });
  readonly linha = computed(() => {
    const s = this.dadoS()?.serie ?? [];
    const max = Math.max(...s.map((p) => p.valor), 1);
    const min = Math.min(...s.map((p) => p.valor), 0);
    return s.map((p, i) => `${(i / Math.max(1, s.length - 1)) * 300},${115 - ((p.valor - min) / (max - min || 1)) * 105}`).join(' ');
  });
  readonly pizza = computed(() => {
    const t = this.top();
    const total = t.reduce((a, p) => a + Math.max(0, p.valor), 0) || 1;
    let acc = 0;
    return `conic-gradient(${t.map((p, i) => { const ini = acc; acc += (Math.max(0, p.valor) / total) * 100; return `${this.cor(i)} ${ini}% ${acc}%`; }).join(',')})`;
  });

  fmt(v: number | null): string { return formatarValor(v, this.unidade); }
  cor(i: number): string { return CORES[i % CORES.length]; }
  largura(v: number): number { const m = Math.max(...this.top().map((p) => p.valor), 1); return Math.max(2, (v / m) * 100); }
  pct(v: number): string { const t = this.top().reduce((a, p) => a + Math.max(0, p.valor), 0) || 1; return `${Math.round((v / t) * 100)}%`; }
}
