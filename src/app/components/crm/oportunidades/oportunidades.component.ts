import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, OnInit, ViewChild, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CurrencyPipe, DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { debounceTime, finalize } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatPaginator, MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatSort, MatSortModule } from '@angular/material/sort';
import { MatTableDataSource, MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  ESTAGIOS, ESTAGIO_COR, ESTAGIO_LABEL, Estagio, Oportunidade, PipelineHttpService, ResumoPipeline,
} from '../../../services/crm/pipeline-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { NovaOportunidadeDialogComponent } from '../dialogs/nova-oportunidade-dialog.component';

const CLASSE: Record<Estagio, string> = {
  PROSPECCAO: 'stage-prospecting', QUALIFICACAO: 'stage-qualification', PROPOSTA: 'stage-proposal',
  NEGOCIACAO: 'stage-negotiation', GANHA: 'stage-won', PERDIDA: 'stage-lost',
};

/** Pipeline de oportunidades integrado a /bff/clientes/oportunidades. Sem mock. */
@Component({
  selector: 'app-oportunidades',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CurrencyPipe, DatePipe, ReactiveFormsModule, MatButtonModule, MatCardModule, MatDialogModule, MatFormFieldModule,
    MatIconModule, MatInputModule, MatMenuModule, MatPaginatorModule, MatProgressBarModule, MatSelectModule, MatSnackBarModule,
    MatSortModule, MatTableModule, MatTooltipModule, HasPermissionDirective],
  templateUrl: './oportunidades.component.html',
  styleUrls: ['./oportunidades.component.scss', './oportunidades.integracao.scss'],
})
export class OportunidadesComponent implements OnInit, AfterViewInit {
  private readonly api = inject(PipelineHttpService);
  private readonly fb = inject(FormBuilder);
  private readonly snack = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  private readonly destroyRef = inject(DestroyRef);

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  readonly dataSource = new MatTableDataSource<Oportunidade>([]);
  readonly resumo = signal<ResumoPipeline | null>(null);
  readonly responsaveis = signal<RefOption[]>([]);
  readonly carregando = signal(false);
  readonly exportando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly total = signal(0);
  readonly estagios = ESTAGIOS;
  readonly estagioLabel: Record<string, string | undefined> = ESTAGIO_LABEL;
  readonly estagioCor: Record<string, string | undefined> = ESTAGIO_COR;
  readonly colunas = ['titulo', 'clienteNome', 'valor', 'probabilidade', 'estagio', 'fechamentoPrevisto', 'responsavelNome', 'acoes'];
  readonly filtros = this.fb.nonNullable.group({ q: '', estagio: '', responsavelId: '' });
  readonly hoje = new Date().toISOString().slice(0, 10);

  ngOnInit(): void {
    this.dataSource.sortingDataAccessor = (o, col) => {
      switch (col) {
        case 'valor': return o.valor ?? 0;
        case 'probabilidade': return o.probabilidade ?? 0;
        case 'estagio': return ESTAGIOS.indexOf(o.estagio);
        case 'fechamentoPrevisto': return o.fechamentoPrevisto ?? '9999';
        default: return String((o as unknown as Record<string, unknown>)[col] ?? '').toLowerCase();
      }
    };
    this.api.opcoes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (o) => this.responsaveis.set(o.responsaveis), error: () => undefined,
    });
    this.filtros.valueChanges.pipe(debounceTime(300), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar());
    this.carregar();
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
  }

  carregar(): void {
    const f = this.filtros.getRawValue();
    this.carregando.set(true);
    this.erro.set(null);
    this.api.resumo(f).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (r) => this.resumo.set(r), error: () => this.resumo.set(null) });
    this.api.listar(f).pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.dataSource.data = l; this.total.set(l.length); },
      error: (e: Error) => { this.dataSource.data = []; this.total.set(0); this.erro.set(e.message); },
    });
  }

  limpar(): void { this.filtros.reset(); }

  filtrarEstagio(e: Estagio): void {
    this.filtros.controls.estagio.setValue(this.filtros.controls.estagio.value === e ? '' : e);
  }

  abrir(o?: Oportunidade): void {
    this.dialog.open(NovaOportunidadeDialogComponent, { width: '760px', maxHeight: '90vh', data: { oportunidade: o } })
      .afterClosed().subscribe((r) => {
        if (r) { this.snack.open(o ? 'Oportunidade atualizada.' : 'Oportunidade criada.', 'OK', { duration: 3000 }); this.carregar(); }
      });
  }

  mover(o: Oportunidade, e: Estagio): void {
    let motivo: string | null = null;
    if (e === 'PERDIDA') {
      motivo = prompt(`Motivo da perda de "${o.titulo}":`)?.trim() ?? null;
      if (!motivo) return;
    }
    this.api.mover(o.id, e, o.version, motivo).subscribe({
      next: () => { this.snack.open(`Movida para ${ESTAGIO_LABEL[e]}.`, 'OK', { duration: 3000 }); this.carregar(); },
      error: (err: Error) => this.snack.open(err.message, 'Fechar', { duration: 5000 }),
    });
  }

  remover(o: Oportunidade): void {
    if (!confirm(`Excluir a oportunidade "${o.titulo}"?`)) return;
    this.api.remover(o.id).subscribe({
      next: () => { this.snack.open('Oportunidade excluída.', 'OK', { duration: 3000 }); this.carregar(); },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  exportar(tipo: 'csv' | 'pdf'): void {
    this.exportando.set(true);
    this.api.relatorio(tipo, this.filtros.getRawValue()).pipe(finalize(() => this.exportando.set(false))).subscribe({
      next: (b) => baixarBlob(b, `oportunidades.${tipo}`),
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  etapa(e: Estagio): { quantidade: number; valorUsd: number } {
    return this.resumo()?.etapas.find((x) => x.estagio === e) ?? { quantidade: 0, valorUsd: 0 };
  }

  classe(e: Estagio): string { return CLASSE[e] ?? ''; }

  atrasada(o: Oportunidade): boolean {
    return !!o.fechamentoPrevisto && o.fechamentoPrevisto < this.hoje && o.estagio !== 'GANHA' && o.estagio !== 'PERDIDA';
  }
}
