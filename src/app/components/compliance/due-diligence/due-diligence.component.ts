import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { debounceTime } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';

import { DueDiligenceHttpService, baixarBlob, mensagemErroCompliance } from '../../../services/compliance/due-diligence-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { NovaScreeningDialogComponent } from '../dialogs/nova-screening-dialog.component';
import { ResolucaoDialogComponent } from '../dialogs/resolucao-dialog.component';
import {
  AbaScreening, NivelRisco, RISCO_LABEL, STATUS_SCREENING_LABEL, Screening, ScreeningFiltro, ScreeningKpis,
  StatusEfetivoScreening, TIPO_SCREENING_LABEL, TipoScreening,
} from '../../../../types/due-diligence';

const ABAS: AbaScreening[] = ['PENDENTE', 'CONCLUIDO', 'SINALIZADO', 'EXPIRADO'];

/** Due Diligence — Screening KYC/AML (Requisitos 6 a 9) sobre o BFF real. Sem mocks. */
@Component({
  selector: 'app-due-diligence',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, ReactiveFormsModule, MatButtonModule, MatCardModule, MatDialogModule, MatFormFieldModule,
    MatIconModule, MatInputModule, MatPaginatorModule, MatProgressBarModule, MatSelectModule, MatSnackBarModule,
    MatTableModule, MatTabsModule, MatTooltipModule, HasPermissionDirective],
  templateUrl: './due-diligence.component.html',
  styleUrls: ['./due-diligence.component.scss'],
})
export class DueDiligenceComponent implements OnInit {
  private readonly svc = inject(DueDiligenceHttpService);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  readonly tipos = (Object.keys(TIPO_SCREENING_LABEL) as TipoScreening[]).map((v) => ({ value: v, label: TIPO_SCREENING_LABEL[v] }));
  readonly riscos = (Object.keys(RISCO_LABEL) as NivelRisco[]).map((v) => ({ value: v, label: RISCO_LABEL[v] }));
  readonly colunas = ['entidade', 'tipo', 'screening', 'status', 'risco', 'analista', 'criado', 'sla', 'acoes'];
  readonly kpis = signal<ScreeningKpis | null>(null);
  readonly itens = signal<Screening[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly aba = signal(0);
  readonly carregando = signal(false);
  readonly erro = signal<string | null>(null);

  readonly filtros = new FormGroup({
    q: new FormControl('', { nonNullable: true }),
    tipoScreening: new FormControl<TipoScreening | ''>('', { nonNullable: true }),
    risco: new FormControl<NivelRisco | ''>('', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.filtros.valueChanges.pipe(debounceTime(350), takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      this.page.set(0);
      this.recarregar();
    });
    this.recarregar();
  }

  private filtro(): ScreeningFiltro {
    return { ...this.filtros.getRawValue(), aba: ABAS[this.aba()] };
  }

  recarregar(): void {
    this.svc.kpis(this.filtro()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (k) => this.kpis.set(k), error: (e) => this.erro.set(mensagemErroCompliance(e, 'Due Diligence')),
    });
    this.carregarLista();
  }

  carregarLista(): void {
    this.carregando.set(true);
    this.svc.listar(this.filtro(), this.page(), this.size()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (p) => { this.itens.set(p.items); this.total.set(p.total); this.carregando.set(false); this.erro.set(null); },
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroCompliance(e, 'Due Diligence')); },
    });
  }

  trocarAba(i: number): void {
    this.aba.set(i);
    this.page.set(0);
    this.carregarLista();
  }

  paginar(e: PageEvent): void {
    this.page.set(e.pageIndex);
    this.size.set(e.pageSize);
    this.carregarLista();
  }

  nova(): void {
    this.dialog.open(NovaScreeningDialogComponent, { width: '760px', maxWidth: '96vw', autoFocus: false })
      .afterClosed().subscribe((d) => {
        if (d) {
          this.snack.open(`Screening criado: ${STATUS_SCREENING_LABEL[d.screening.status as StatusEfetivoScreening]}.`, 'OK', { duration: 3500 });
          this.recarregar();
        }
      });
  }

  abrir(s: Screening): void {
    this.dialog.open(ResolucaoDialogComponent, { width: '820px', maxWidth: '96vw', maxHeight: '94vh', autoFocus: false, data: { id: s.id } })
      .afterClosed().subscribe((alterou) => { if (alterou) this.recarregar(); });
  }

  exportar(): void {
    this.svc.csv(this.filtro()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (b) => baixarBlob(b, 'due-diligence.csv'),
      error: (e) => this.erro.set(mensagemErroCompliance(e, 'Due Diligence')),
    });
  }

  sla(s: Screening): string {
    if (s.status === 'CONCLUIDO' || s.diasRestantesSla === null || s.diasRestantesSla === undefined) return '—';
    if (s.diasRestantesSla < 0) return 'Expirado';
    return s.diasRestantesSla === 1 ? '1 dia restante' : `${s.diasRestantesSla} dias restantes`;
  }

  tipoLabel(t: TipoScreening | null): string { return t ? TIPO_SCREENING_LABEL[t] : '—'; }
  statusLabel(s: StatusEfetivoScreening): string { return STATUS_SCREENING_LABEL[s]; }
  riscoLabel(r: NivelRisco | null): string { return r ? RISCO_LABEL[r] : '—'; }
  classeStatus(s: StatusEfetivoScreening): string {
    return ({ PENDENTE: 'status-pending', EM_ANALISE: 'status-in-progress', CONCLUIDO: 'status-completed', SINALIZADO: 'status-flagged', EXPIRADO: 'status-expired' })[s];
  }
  classeRisco(r: NivelRisco | null): string {
    return r ? ({ BAIXO: 'risk-low', MEDIO: 'risk-medium', ALTO: 'risk-high', CRITICO: 'risk-critical' })[r] : '';
  }
}
