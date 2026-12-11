import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { debounceTime, filter, interval } from 'rxjs';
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
import { MatTooltipModule } from '@angular/material/tooltip';

import { SancoesHttpService, baixarBlob, mensagemErroCompliance } from '../../../services/compliance/due-diligence-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import {
  ListaSancoes, STATUS_SANCAO_LABEL, SancoesFiltro, SancoesKpis, StatusVerificacaoSancao, TIPO_ENTIDADE_LABEL,
  TipoEntidadeSancao, VerificacaoSancao,
} from '../../../../types/sancoes';
import { ListasSancoesDialogComponent, NovaVerificacaoDialogComponent, VerificacaoSancaoDialogComponent } from './sancoes-dialogs.component';

const REFRESH_MS = 60_000;

/** Sanções — Screening (Requisitos 10 a 13) sobre o BFF real. Atualiza a cada 60 s com a aba visível. Sem mocks. */
@Component({
  selector: 'app-sancoes',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, ReactiveFormsModule, MatButtonModule, MatCardModule, MatDialogModule, MatFormFieldModule,
    MatIconModule, MatInputModule, MatPaginatorModule, MatProgressBarModule, MatSelectModule, MatSnackBarModule,
    MatTableModule, MatTooltipModule, HasPermissionDirective],
  templateUrl: './sancoes.component.html',
  styleUrls: ['./sancoes.component.scss'],
})
export class SancoesComponent implements OnInit {
  private readonly svc = inject(SancoesHttpService);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  readonly colunas = ['entidade', 'tipo', 'lista', 'confianca', 'pais', 'status', 'ultima', 'acoes'];
  readonly status = (Object.keys(STATUS_SANCAO_LABEL) as StatusVerificacaoSancao[]).map((v) => ({ value: v, label: STATUS_SANCAO_LABEL[v] }));
  readonly tipos = (Object.keys(TIPO_ENTIDADE_LABEL) as TipoEntidadeSancao[]).map((v) => ({ value: v, label: TIPO_ENTIDADE_LABEL[v] }));
  readonly kpis = signal<SancoesKpis | null>(null);
  readonly listas = signal<ListaSancoes[]>([]);
  readonly itens = signal<VerificacaoSancao[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly naoConfigurado = signal<string | null>(null);
  readonly carregando = signal(false);
  readonly erro = signal<string | null>(null);

  readonly filtros = new FormGroup({
    q: new FormControl('', { nonNullable: true }),
    listaId: new FormControl('', { nonNullable: true }),
    status: new FormControl<StatusVerificacaoSancao | ''>('', { nonNullable: true }),
    tipoEntidade: new FormControl<TipoEntidadeSancao | ''>('', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.filtros.valueChanges.pipe(debounceTime(350), takeUntilDestroyed(this.destroyRef)).subscribe(() => { this.page.set(0); this.carregarLista(); });
    interval(REFRESH_MS).pipe(filter(() => document.visibilityState === 'visible'), takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.recarregar(true));
    this.recarregar();
  }

  private filtro(): SancoesFiltro { return this.filtros.getRawValue(); }

  recarregar(silencioso = false): void {
    this.svc.kpis().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (k) => this.kpis.set(k), error: (e) => this.falha(e) });
    this.svc.listas().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => this.listas.set(l), error: () => undefined });
    this.carregarLista(silencioso);
  }

  carregarLista(silencioso = false): void {
    if (!silencioso) this.carregando.set(true);
    this.svc.listar(this.filtro(), this.page(), this.size()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (p) => { this.itens.set(p.items); this.total.set(p.total); this.naoConfigurado.set(p.naoConfigurado ?? null); this.carregando.set(false); this.erro.set(null); },
      error: (e) => { this.carregando.set(false); this.falha(e); },
    });
  }

  paginar(e: PageEvent): void { this.page.set(e.pageIndex); this.size.set(e.pageSize); this.carregarLista(); }

  nova(): void {
    this.dialog.open(NovaVerificacaoDialogComponent, { width: '640px', maxWidth: '96vw', autoFocus: false }).afterClosed().subscribe((r?: VerificacaoSancao[]) => {
      if (!r) return;
      const matches = r.filter((x) => x.status === 'MATCH_POTENCIAL' || x.status === 'MATCH_CONFIRMADO').length;
      this.snack.open(matches ? `${matches} correspondência(s) encontrada(s). Revise.` : 'Nenhuma correspondência nas listas ativas.', 'OK', { duration: 4000 });
      this.recarregar();
    });
  }

  gerenciarListas(): void {
    this.dialog.open(ListasSancoesDialogComponent, { width: '900px', maxWidth: '96vw', maxHeight: '94vh', autoFocus: false })
      .afterClosed().subscribe((alterou) => { if (alterou) this.recarregar(); });
  }

  ver(v: VerificacaoSancao): void {
    this.dialog.open(VerificacaoSancaoDialogComponent, { width: '760px', maxWidth: '96vw', maxHeight: '94vh', autoFocus: false, data: { id: v.id } })
      .afterClosed().subscribe((alterou) => { if (alterou) this.recarregar(); });
  }

  reverificar(v: VerificacaoSancao): void {
    this.svc.reverificar(v.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.snack.open('Entidade verificada novamente.', 'OK', { duration: 3000 }); this.recarregar(); },
      error: (e) => this.falha(e),
    });
  }

  exportarCsv(): void {
    this.svc.csv(this.filtro()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (b) => baixarBlob(b, 'sancoes.csv'), error: (e) => this.falha(e) });
  }

  exportarPdf(): void {
    this.svc.pdf(this.filtro()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (b) => baixarBlob(b, 'sancoes.pdf'), error: (e) => this.falha(e) });
  }

  private falha(e: unknown): void { this.erro.set(mensagemErroCompliance(e, 'Sanções')); }

  tipoLabel(t: TipoEntidadeSancao): string { return TIPO_ENTIDADE_LABEL[t] ?? t; }
  statusLabel(s: StatusVerificacaoSancao): string { return STATUS_SANCAO_LABEL[s] ?? s; }
  classeConfianca(c: number): string { return c >= 80 ? 'high' : c >= 60 ? 'medium' : 'low'; }
}
