import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, OnInit, ViewChild, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { debounceTime, finalize } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginator, MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatSort, MatSortModule } from '@angular/material/sort';
import { MatTableDataSource, MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  AREA_LABEL, RelatoriosOperacionaisHttpService, Requisito, ResumoCompliance, STATUS_REQ_LABEL,
} from '../../../services/relatorios/relatorios-operacionais-http.service';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';

/** Relatório de Compliance integrado a /bff/relatorios/compliance (requisitos calculados de dados reais). Sem mock. */
@Component({
  selector: 'app-relatorios-compliance',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, ReactiveFormsModule, MatButtonModule, MatCardModule, MatFormFieldModule, MatIconModule, MatInputModule,
    MatPaginatorModule, MatProgressBarModule, MatSelectModule, MatSnackBarModule, MatSortModule, MatTableModule, MatTooltipModule,
    HasPermissionDirective],
  templateUrl: './relatorios-compliance.component.html',
  styleUrls: ['./relatorios-compliance.component.scss', '../relatorios.integracao.scss'],
})
export class RelatoriosComplianceComponent implements OnInit, AfterViewInit {
  private readonly api = inject(RelatoriosOperacionaisHttpService);
  private readonly snack = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  readonly dataSource = new MatTableDataSource<Requisito>([]);
  readonly resumo = signal<ResumoCompliance | null>(null);
  readonly carregando = signal(false);
  readonly exportando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly total = signal(0);
  readonly areaLabel: Record<string, string | undefined> = AREA_LABEL;
  readonly stLabel: Record<string, string | undefined> = STATUS_REQ_LABEL;
  readonly areas = Object.keys(AREA_LABEL);
  readonly statuses = Object.keys(STATUS_REQ_LABEL);
  readonly colunas = ['area', 'requisito', 'baseLegal', 'status', 'risco', 'prazo', 'avaliadoEm', 'acoesPendentes', 'rota'];
  readonly filtros = new FormGroup({
    q: new FormControl('', { nonNullable: true }),
    area: new FormControl('', { nonNullable: true }),
    status: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.dataSource.sortingDataAccessor = (r, col) => {
      const v = (r as unknown as Record<string, unknown>)[col];
      return typeof v === 'number' ? v : String(v ?? '').toLowerCase();
    };
    this.api.compResumo().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (s) => this.resumo.set(s), error: () => this.resumo.set(null) });
    this.filtros.valueChanges.pipe(debounceTime(300), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar());
    this.carregar();
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
  }

  carregar(): void {
    this.carregando.set(true);
    this.erro.set(null);
    this.api.compRequisitos(this.filtros.getRawValue()).pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (l) => { this.dataSource.data = l; this.total.set(l.length); },
        error: (e: Error) => { this.dataSource.data = []; this.total.set(0); this.erro.set(e.message); },
      });
  }

  filtrarArea(a: string): void { this.filtros.controls.area.setValue(this.filtros.controls.area.value === a ? '' : a); }

  limpar(): void { this.filtros.reset(); }

  abrir(r: Requisito): void { if (r.rota) this.router.navigateByUrl(r.rota); }

  exportar(tipo: 'pdf' | 'xlsx'): void {
    this.exportando.set(true);
    this.api.arquivo('compliance', tipo, this.filtros.getRawValue()).pipe(finalize(() => this.exportando.set(false))).subscribe({
      next: (b) => baixarBlob(b, `relatorio-compliance.${tipo}`),
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  classeRisco(r: number): string { return r >= 70 ? 'risk-critical' : r >= 40 ? 'risk-high' : r >= 15 ? 'risk-medium' : 'risk-low'; }
}
