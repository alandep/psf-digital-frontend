import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { finalize } from 'rxjs';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import {
  AutomacaoHttpService, CATEGORIA_LABEL, Execucao, GATILHO_LABEL, HistoricoKpis, Regra, STATUS_EXEC_LABEL,
} from '../../../services/automacao/automacao-http.service';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';

const ORIGEM_LABEL: Record<string, string> = {
  MANUAL: 'Manual', AGENDAMENTO: 'Agendamento', EVENTO: 'Evento', CONDICAO: 'Condição', WEBHOOK: 'Webhook',
};

/** Histórico de execuções das regras de automação (/bff/automacao/execucoes). Sem mock. */
@Component({
  selector: 'app-historico-automacao',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    DatePipe, ReactiveFormsModule, MatCardModule, MatButtonModule, MatIconModule, MatTableModule, MatPaginatorModule,
    MatFormFieldModule, MatSelectModule, MatSnackBarModule, MatProgressBarModule, MatTooltipModule, HasPermissionDirective,
  ],
  templateUrl: './historico-automacao.component.html',
  styleUrls: ['./historico-automacao.component.scss'],
})
export class HistoricoAutomacaoComponent implements OnInit {
  private readonly api = inject(AutomacaoHttpService);
  private readonly fb = inject(FormBuilder);
  private readonly snack = inject(MatSnackBar);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);

  readonly itens = signal<Execucao[]>([]);
  readonly total = signal(0);
  readonly pagina = signal(0);
  readonly tamanho = signal(20);
  readonly kpis = signal<HistoricoKpis | null>(null);
  readonly regras = signal<Regra[]>([]);
  readonly carregando = signal(false);
  readonly exportando = signal(false);
  readonly erro = signal<string | null>(null);

  readonly statusLabel: Record<string, string | undefined> = STATUS_EXEC_LABEL;
  readonly statuses = Object.keys(STATUS_EXEC_LABEL);
  readonly catLabel: Record<string, string | undefined> = CATEGORIA_LABEL;
  readonly periodos: { valor: number | null; rotulo: string }[] = [
    { valor: 1, rotulo: 'Hoje' }, { valor: 7, rotulo: 'Últimos 7 dias' },
    { valor: 30, rotulo: 'Últimos 30 dias' }, { valor: 90, rotulo: 'Últimos 90 dias' }, { valor: null, rotulo: 'Todo o período' },
  ];
  readonly colunas = ['iniciadoEm', 'regra', 'categoria', 'gatilho', 'status', 'duracao', 'entidades', 'resultado', 'erro'];

  readonly filtros = this.fb.group({
    status: this.fb.nonNullable.control(''),
    regraId: this.fb.nonNullable.control(''),
    dias: this.fb.control<number | null>(30),
  });

  ngOnInit(): void {
    const regraId = this.route.snapshot.queryParamMap.get('regraId');
    if (regraId) this.filtros.patchValue({ regraId }, { emitEvent: false });
    this.api.regras().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => this.regras.set([...r].sort((a, b) => a.nome.localeCompare(b.nome, 'pt-BR'))),
      error: () => this.regras.set([]),
    });
    this.filtros.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => { this.pagina.set(0); this.carregar(); });
    this.carregar();
  }

  private filtro(): { regraId?: string; status?: string; dias?: number | null } {
    const v = this.filtros.getRawValue();
    return { regraId: v.regraId || undefined, status: v.status || undefined, dias: v.dias };
  }

  carregar(): void {
    const f = this.filtro();
    this.api.historicoKpis(f.dias).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (k) => this.kpis.set(k),
      error: () => this.kpis.set(null),
    });
    this.buscarPagina();
  }

  private buscarPagina(): void {
    this.carregando.set(true);
    this.erro.set(null);
    this.api.execucoes(this.filtro(), this.pagina(), this.tamanho())
      .pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (p) => { this.itens.set(p.items); this.total.set(p.total); },
        error: (e: Error) => { this.itens.set([]); this.total.set(0); this.erro.set(e.message); },
      });
  }

  paginar(e: PageEvent): void {
    this.pagina.set(e.pageIndex);
    this.tamanho.set(e.pageSize);
    this.buscarPagina();
  }

  limpar(): void { this.filtros.reset({ status: '', regraId: '', dias: 30 }); }

  exportar(): void {
    this.exportando.set(true);
    this.api.csv(this.filtro()).pipe(finalize(() => this.exportando.set(false))).subscribe({
      next: (b) => baixarBlob(b, `historico-automacao-${new Date().toISOString().slice(0, 10)}.csv`),
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  duracao(ms: number | null | undefined): string {
    if (ms === null || ms === undefined) return '—';
    if (ms < 1000) return `${ms} ms`;
    if (ms < 60_000) return `${(ms / 1000).toLocaleString('pt-BR', { maximumFractionDigits: 1 })} s`;
    const min = Math.floor(ms / 60_000);
    return `${min} min ${Math.round((ms % 60_000) / 1000)} s`;
  }

  gatilho(g: string): string { return (GATILHO_LABEL as Record<string, string>)[g] ?? ORIGEM_LABEL[g] ?? g; }

  origem(o: string): string { return ORIGEM_LABEL[o] ?? o; }
}
