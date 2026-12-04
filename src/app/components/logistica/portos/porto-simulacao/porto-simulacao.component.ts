import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { PortosHttpService, portoErrorMessage } from '../../../../services/logistics/portos-http.service';
import { ProdutoHttpService } from '../../../../services/produto/produto-http.service';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import { toIsoDate } from '../../../../shared/date/date-utils';
import { PortoSimulacaoResposta } from '../../../../../types/portos';

function hoje(): Date {
  const d = new Date();
  return new Date(d.getFullYear(), d.getMonth(), d.getDate());
}

@Component({
  selector: 'app-porto-simulacao',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    ReactiveFormsModule, MatFormFieldModule, MatInputModule, MatDatepickerModule, MatButtonModule, MatIconModule,
    MatProgressBarModule, RefAutocompleteComponent,
  ],
  providers: PT_BR_DATE_PROVIDERS,
  template: `
    <section class="sim">
      <h3><mat-icon>auto_awesome</mat-icon> Simulação de Exportação com IA</h3>
      <form [formGroup]="form" (ngSubmit)="simular()" novalidate>
        <div class="grid">
          <app-ref-autocomplete label="Produto" formControlName="product" [options]="produtos()"
                                [loading]="carregando()" [required]="true" placeholder="Buscar produto..."></app-ref-autocomplete>
          <mat-form-field appearance="outline">
            <mat-label>Quantidade (ton)</mat-label>
            <input matInput type="number" min="0" step="any" formControlName="quantity" required>
            @if (form.controls.quantity.hasError('required')) { <mat-error>Informe a quantidade</mat-error> }
            @else if (form.controls.quantity.hasError('min')) { <mat-error>A quantidade deve ser maior que zero</mat-error> }
            @else if (form.controls.quantity.hasError('server')) { <mat-error>{{ form.controls.quantity.getError('server') }}</mat-error> }
          </mat-form-field>
          <app-ref-autocomplete label="Origem" formControlName="origin" [options]="portos()"
                                [loading]="carregando()" [required]="true" placeholder="Buscar porto de origem..."></app-ref-autocomplete>
          <app-ref-autocomplete label="Destino" formControlName="destination" [options]="portos()"
                                [loading]="carregando()" [required]="true" placeholder="Buscar porto de destino..."></app-ref-autocomplete>
          <app-ref-autocomplete label="Incoterm" formControlName="incoterm" [options]="incoterms()"
                                [loading]="carregando()" [required]="true" placeholder="Buscar incoterm..."></app-ref-autocomplete>
          <mat-form-field appearance="outline">
            <mat-label>Data prevista</mat-label>
            <input matInput [matDatepicker]="picker" [min]="minimo" formControlName="date" placeholder="dd/mm/aaaa" required>
            <mat-datepicker-toggle matIconSuffix [for]="picker"></mat-datepicker-toggle>
            <mat-datepicker #picker></mat-datepicker>
            @if (form.controls.date.hasError('required')) { <mat-error>Informe a data prevista</mat-error> }
            @else if (form.controls.date.hasError('matDatepickerMin')) { <mat-error>A data prevista não pode ser anterior a hoje</mat-error> }
            @else if (form.controls.date.hasError('matDatepickerParse')) { <mat-error>Use o formato dd/mm/aaaa</mat-error> }
            @else if (form.controls.date.hasError('server')) { <mat-error>{{ form.controls.date.getError('server') }}</mat-error> }
          </mat-form-field>
        </div>
        <div class="actions">
          <button mat-flat-button color="primary" type="submit" [disabled]="simulando()">
            <mat-icon>play_arrow</mat-icon> Simular
          </button>
        </div>
      </form>

      @if (simulando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
      @if (erro()) { <div class="error" role="alert">{{ erro() }}</div> }

      @if (resposta(); as r) {
        <div class="result">
          @if (r.resultado.semDados || !r.resultado.valor) {
            <p class="nodata" role="status">Histórico insuficiente para simular esta rota</p>
            @if (r.resultado.motivo) { <p class="muted">{{ r.resultado.motivo }}</p> }
          } @else {
            @let v = r.resultado.valor;
            <dl class="kpis">
              <div><dt>Melhor porto</dt><dd>{{ v.bestPort }}</dd></div>
              <div><dt>Melhor rota</dt><dd>{{ v.bestRoute || 'Sem dados' }}</dd></div>
              <div><dt>Custo estimado</dt><dd>{{ moeda(v.estimatedCost) }}</dd></div>
              <div><dt>Tempo estimado</dt><dd>{{ dias(v.estimatedTime) }}</dd></div>
              <div><dt>ETA</dt><dd>{{ dataBr(v.eta) }}</dd></div>
              <div><dt>Taxa de atraso</dt><dd>{{ pct(v.delayRate) }}</dd></div>
              <div><dt>Amostra (embarques)</dt><dd>{{ v.sampleSize }}</dd></div>
            </dl>
            <h4>Alternativas</h4>
            @if (v.alternatives.length === 0) { <p class="muted">Sem alternativas com histórico.</p> }
            @else {
              <table class="tbl">
                <thead><tr><th>#</th><th>Porto</th><th>Rota</th><th>Custo</th><th>Tempo</th><th>Taxa de atraso</th><th>Amostra</th></tr></thead>
                <tbody>
                  @for (a of v.alternatives; track a.position) {
                    <tr>
                      <td>{{ a.position }}</td><td>{{ a.port }}</td><td>{{ a.route || 'Sem dados' }}</td>
                      <td>{{ moeda(a.cost) }}</td><td>{{ dias(a.time) }}</td><td>{{ pct(a.delayRate) }}</td><td>{{ a.sampleSize }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            }
          }
          @if (r.explanation) {
            <div class="ai">
              <h4><mat-icon>auto_awesome</mat-icon> Explicação <span class="badge">Gerado por IA</span></h4>
              <p>{{ r.explanation }}</p>
            </div>
          }
          @if (r.aiNotice) { <p class="notice" role="status">{{ r.aiNotice }}</p> }
        </div>
      }
    </section>
  `,
  styles: [`
    :host { display: block; }
    h3 { display: flex; align-items: center; gap: 6px; margin: 0 0 12px; }
    .grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 0 16px; }
    @media (max-width: 900px) { .grid { grid-template-columns: repeat(2, 1fr); } }
    @media (max-width: 600px) { .grid { grid-template-columns: 1fr; } }
    .actions { display: flex; justify-content: flex-end; }
    .error { background: #fef2f2; color: #991b1b; padding: 8px 12px; border-radius: 6px; margin: 12px 0; }
    .result { margin-top: 16px; }
    .kpis { display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; }
    @media (max-width: 900px) { .kpis { grid-template-columns: repeat(2, 1fr); } }
    dt { font-size: 12px; color: #64748b; }
    dd { margin: 2px 0 0; font-weight: 600; }
    .muted { color: #64748b; font-size: 13px; }
    .nodata { font-weight: 600; padding: 12px; background: #f1f5f9; border-radius: 8px; }
    .tbl { width: 100%; border-collapse: collapse; }
    .tbl th, .tbl td { text-align: left; padding: 6px 8px; border-bottom: 1px solid #e2e8f0; }
    .ai { margin-top: 16px; padding: 12px; border: 1px dashed #818cf8; border-radius: 8px; background: #f5f3ff; }
    .ai h4 { display: flex; align-items: center; gap: 6px; margin: 0 0 6px; }
    .badge { font-size: 12px; background: #e0e7ff; color: #3730a3; border-radius: 10px; padding: 2px 8px; }
    .notice { color: #92400e; background: #fffbeb; padding: 6px 10px; border-radius: 6px; }
  `],
})
export class PortoSimulacaoComponent implements OnInit {
  private readonly svc = inject(PortosHttpService);
  private readonly produtosSvc = inject(ProdutoHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly minimo = hoje();
  readonly produtos = signal<RefOption[]>([]);
  readonly portos = signal<RefOption[]>([]);
  readonly incoterms = signal<RefOption[]>([]);
  readonly carregando = signal(false);
  readonly simulando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly resposta = signal<PortoSimulacaoResposta | null>(null);

  readonly form = new FormGroup({
    product: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    quantity: new FormControl<number | null>(null, [Validators.required, Validators.min(0.000001)]),
    origin: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    destination: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    incoterm: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    date: new FormControl<Date | null>(null, [Validators.required]),
  });

  ngOnInit(): void {
    this.carregando.set(true);
    let pendentes = 3;
    const fim = (): void => { if (--pendentes === 0) this.carregando.set(false); };
    const falha = (e: unknown): void => { this.erro.set(portoErrorMessage(e, 'Não foi possível carregar as opções do formulário.')); fim(); };
    // Produto: value = id do cadastro (o backend resolve por id); rótulo = nome (NCM).
    this.produtosSvc.listar().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => {
        this.produtos.set((l ?? []).filter((p) => !!p.name)
          .map((p) => ({ value: p.id, nome: p.name as string, codigo: p.ncm ?? null })));
        fim();
      },
      error: falha,
    });
    this.svc.portosReferencia().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.portos.set(l); fim(); }, error: falha,
    });
    this.svc.incoterms().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.incoterms.set(l); fim(); }, error: falha,
    });
  }

  simular(): void {
    this.erro.set(null);
    this.form.markAllAsTouched();
    if (this.form.invalid || this.simulando()) return;
    const v = this.form.getRawValue();
    const date = toIsoDate(v.date);
    if (!date || v.quantity === null) return;
    this.simulando.set(true);
    this.resposta.set(null);
    this.svc.simular({
      product: v.product,
      quantity: Number(v.quantity),
      origin: v.origin,
      destination: v.destination,
      incoterm: v.incoterm,
      date,
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => { this.resposta.set(r); this.simulando.set(false); },
      error: (e: { status?: number; message?: string; errors?: unknown }) => {
        this.simulando.set(false);
        const lista = Array.isArray(e?.errors) ? (e.errors as { field?: string; message?: string }[]) : [];
        let marcou = false;
        for (const it of lista) {
          const ctrl = it.field ? this.form.get(it.field) : null;
          if (ctrl) { ctrl.setErrors({ ...(ctrl.errors ?? {}), server: it.message ?? 'Valor inválido' }); ctrl.markAsTouched(); marcou = true; }
        }
        this.erro.set(marcou && e.status === 422 ? 'Corrija os campos destacados.' : portoErrorMessage(e, 'Não foi possível simular a exportação.'));
      },
    });
  }

  moeda(v: number | null | undefined): string {
    return v === null || v === undefined ? 'Sem dados' : v.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' });
  }

  dias(v: number | null | undefined): string {
    return v === null || v === undefined ? 'Sem dados' : `${v.toLocaleString('pt-BR', { maximumFractionDigits: 1 })} dias`;
  }

  pct(v: number | null | undefined): string {
    return v === null || v === undefined ? 'Sem dados' : `${(v * 100).toLocaleString('pt-BR', { maximumFractionDigits: 1 })}%`;
  }

  dataBr(iso: string | null | undefined): string {
    if (!iso) return 'Sem dados';
    const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso);
    return m ? `${m[3]}/${m[2]}/${m[1]}` : iso;
  }
}
