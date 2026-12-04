import { ChangeDetectionStrategy, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';

import { LogisticsHttpService } from '../../../../services/logistics/logistics-http.service';
import { AuditoriaItem, Embarque } from '../../../../../types/embarque';
import { TAB_STYLES, formatarDataHora } from './embarque-tab.shared';

const PAGE_SIZE = 50;

interface Mudanca { campo: string; de: string; para: string; }

@Component({
  selector: 'app-embarque-auditoria-tab',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, MatIconModule, MatProgressSpinnerModule],
  styles: [TAB_STYLES],
  template: `
    <h3 class="tab-title"><mat-icon>history</mat-icon> Auditoria</h3>

    @if (!embarqueId()) {
      <div class="aviso-salvar"><mat-icon>info</mat-icon> Salve o embarque para habilitar</div>
    } @else {
      @if (erro()) { <p class="erro" role="alert">{{ erro() }}</p> }
      <div class="cards-grid">
        <div class="card">
          <div class="label">Criado em</div>
          <div class="value">{{ dt(resumo()?.createdAt) || '—' }}</div>
        </div>
        <div class="card">
          <div class="label">Criado por</div>
          <div class="value">{{ resumo()?.createdByName || '—' }}</div>
        </div>
        <div class="card">
          <div class="label">Atualizado em</div>
          <div class="value">{{ dt(resumo()?.updatedAt) || '—' }}</div>
        </div>
        <div class="card">
          <div class="label">Atualizado por</div>
          <div class="value">{{ resumo()?.updatedByName || '—' }}</div>
        </div>
      </div>

      <div class="card" style="margin-top:16px">
        <div class="actions" style="justify-content:space-between;margin:0 0 8px">
          <h4 style="margin:0">Histórico de alterações</h4>
          <button mat-stroked-button type="button" (click)="exportar()" [disabled]="exportando()">
            <mat-icon>file_download</mat-icon> Exportar CSV
          </button>
        </div>
        @if (erroExport()) { <p class="erro" role="alert">{{ erroExport() }}</p> }
        @if (carregando() && itens().length === 0) { <mat-spinner diameter="28"></mat-spinner> }
        @if (!carregando() && itens().length === 0 && !erro()) {
          <p class="muted">Nenhum registro de auditoria para este embarque.</p>
        }
        @if (itens().length) {
          <table class="tbl">
            <thead><tr><th>Data/hora</th><th>Usuário</th><th>Ação</th><th>Alterações (de → para)</th></tr></thead>
            <tbody>
              @for (i of itens(); track i.id) {
                <tr>
                  <td>{{ dt(i.createdAt) }}</td>
                  <td>{{ i.userName || '—' }}</td>
                  <td><span class="badge">{{ i.action }}</span></td>
                  <td>
                    @for (m of mudancas(i); track m.campo) {
                      <div><strong>{{ m.campo }}</strong>: {{ m.de }} → {{ m.para }}</div>
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
          <div class="actions">
            <span class="muted">Exibindo {{ itens().length }} de {{ total() }}</span>
            @if (itens().length < total()) {
              <button mat-button type="button" (click)="carregarMais()" [disabled]="carregando()">Carregar mais</button>
            }
          </div>
        }
      </div>
    }
  `
})
export class EmbarqueAuditoriaTabComponent {
  readonly embarqueId = input<string | null>(null);
  readonly somenteLeitura = input(false);

  private readonly api = inject(LogisticsHttpService);

  readonly resumo = signal<Embarque['auditoria'] | null>(null);
  readonly itens = signal<AuditoriaItem[]>([]);
  readonly total = signal(0);
  readonly pagina = signal(0);
  readonly carregando = signal(false);
  readonly erro = signal('');
  readonly exportando = signal(false);
  readonly erroExport = signal('');

  readonly dt = (v: string | null | undefined) => formatarDataHora(v);

  constructor() {
    effect(() => {
      const id = this.embarqueId();
      untracked(() => {
        this.itens.set([]);
        this.total.set(0);
        this.pagina.set(0);
        this.resumo.set(null);
        this.erro.set('');
        if (id) {
          this.api.getEmbarqueById(id).subscribe({
            next: (e) => this.resumo.set(e.auditoria ?? null),
            error: (e: Error) => this.erro.set(e.message)
          });
          this.carregarPagina(id, 0);
        }
      });
    });
  }

  mudancas(i: AuditoriaItem): Mudanca[] {
    const campos = i.changedFields ?? {};
    return Object.entries(campos).map(([campo, v]) => {
      if (v && typeof v === 'object' && ('from' in v || 'to' in v || 'de' in v || 'para' in v)) {
        const o = v as Record<string, unknown>;
        return { campo, de: this.txt(o['from'] ?? o['de']), para: this.txt(o['to'] ?? o['para']) };
      }
      return { campo, de: '—', para: this.txt(v) };
    });
  }

  private txt(v: unknown): string {
    if (v === null || v === undefined || v === '') return '—';
    return typeof v === 'object' ? JSON.stringify(v) : String(v);
  }

  private carregarPagina(id: string, page: number): void {
    this.carregando.set(true);
    this.api.listarAuditoria(id, page, PAGE_SIZE).subscribe({
      next: (p) => {
        this.itens.update((atual) => [...atual, ...p.items]);
        this.total.set(p.total);
        this.pagina.set(p.page);
        this.carregando.set(false);
      },
      error: (e: Error) => { this.erro.set(e.message); this.carregando.set(false); }
    });
  }

  carregarMais(): void {
    const id = this.embarqueId();
    if (id) this.carregarPagina(id, this.pagina() + 1);
  }

  exportar(): void {
    const id = this.embarqueId();
    if (!id) return;
    this.exportando.set(true);
    this.erroExport.set('');
    this.api.exportarAuditoriaCsv(id).subscribe({
      next: (blob) => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = `auditoria-embarque-${id}.csv`;
        a.click();
        URL.revokeObjectURL(url);
        this.exportando.set(false);
      },
      error: (e: Error) => { this.erroExport.set(e.message); this.exportando.set(false); }
    });
  }
}
