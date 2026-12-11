import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, OnInit, ViewChild, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CurrencyPipe, DatePipe } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { debounceTime, finalize } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDatepickerModule } from '@angular/material/datepicker';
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
  EmbarqueRelatorio, FiltroLogistico, RelatoriosOperacionaisHttpService, ResumoLogistico,
} from '../../../services/relatorios/relatorios-operacionais-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { toIsoDate } from '../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';

/** Relatório Logístico integrado a /bff/relatorios/logistica. Sem mock. */
@Component({
  selector: 'app-relatorios-logistica',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  providers: [...PT_BR_DATE_PROVIDERS],
  imports: [CurrencyPipe, DatePipe, ReactiveFormsModule, MatButtonModule, MatCardModule, MatDatepickerModule, MatFormFieldModule,
    MatIconModule, MatInputModule, MatPaginatorModule, MatProgressBarModule, MatSelectModule, MatSnackBarModule, MatSortModule,
    MatTableModule, MatTooltipModule, HasPermissionDirective, RefAutocompleteComponent],
  templateUrl: './relatorios-logistica.component.html',
  styleUrls: ['./relatorios-logistica.component.scss', '../relatorios.integracao.scss'],
})
export class RelatoriosLogisticaComponent implements OnInit, AfterViewInit {
  private readonly api = inject(RelatoriosOperacionaisHttpService);
  private readonly snack = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  readonly dataSource = new MatTableDataSource<EmbarqueRelatorio>([]);
  readonly resumo = signal<ResumoLogistico | null>(null);
  readonly portos = signal<RefOption[]>([]);
  readonly armadores = signal<RefOption[]>([]);
  readonly carregando = signal(false);
  readonly exportando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly total = signal(0);
  readonly stLabel: Record<string, string | undefined> = { PLANEJADO: 'Planejado', EM_TRANSITO: 'Em trânsito', ENTREGUE: 'Entregue' };
  readonly colunas = ['referencia', 'navio', 'origem', 'destino', 'containers', 'partida', 'chegada', 'transitDias', 'status', 'armador',
    'custo', 'pontual', 'atrasoDias'];
  readonly filtros = new FormGroup({
    q: new FormControl('', { nonNullable: true }),
    dataInicio: new FormControl<Date | null>(null),
    dataFim: new FormControl<Date | null>(null),
    portoOrigem: new FormControl('', { nonNullable: true }),
    armador: new FormControl('', { nonNullable: true }),
    status: new FormControl('', { nonNullable: true }),
  });
  private opcoesCarregadas = false;

  ngOnInit(): void {
    this.filtros.valueChanges.pipe(debounceTime(350), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar());
    this.carregar();
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
  }

  private filtro(): FiltroLogistico {
    const v = this.filtros.getRawValue();
    return { ...v, dataInicio: toIsoDate(v.dataInicio), dataFim: toIsoDate(v.dataFim) };
  }

  carregar(): void {
    const f = this.filtro();
    this.carregando.set(true);
    this.erro.set(null);
    this.api.logResumo(f).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (r) => this.resumo.set(r), error: () => this.resumo.set(null) });
    this.api.logEmbarques(f).pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => {
        this.dataSource.data = l;
        this.total.set(l.length);
        if (!this.opcoesCarregadas) {
          this.opcoesCarregadas = true;
          const op = (xs: (string | null)[]) => [...new Set(xs.filter((x): x is string => !!x))].sort().map((x) => ({ value: x, nome: x }));
          this.portos.set(op(l.map((e) => e.origem)));
          this.armadores.set(op(l.map((e) => e.armador)));
        }
      },
      error: (e: Error) => { this.dataSource.data = []; this.total.set(0); this.erro.set(e.message); },
    });
  }

  filtrarPorto(p: string): void { this.filtros.controls.portoOrigem.setValue(this.filtros.controls.portoOrigem.value === p ? '' : p); }

  limpar(): void { this.filtros.reset({ q: '', dataInicio: null, dataFim: null, portoOrigem: '', armador: '', status: '' }); }

  exportar(tipo: 'pdf' | 'xlsx'): void {
    this.exportando.set(true);
    this.api.arquivo('logistica', tipo, { ...this.filtro() }).pipe(finalize(() => this.exportando.set(false))).subscribe({
      next: (b) => baixarBlob(b, `relatorio-logistico.${tipo}`),
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  abrir(e: EmbarqueRelatorio): void { this.router.navigate(['/home-logged/logistica/embarques'], { queryParams: { q: e.referencia } }); }

  classeStatus(s: string): string { return s === 'ENTREGUE' ? 'status-entregue' : s === 'EM_TRANSITO' ? 'status-transito' : 'status-planejado'; }

  classeOtif(o: number | null): string { return o === null ? '' : o >= 90 ? 'bar-excellent' : o >= 75 ? 'bar-good' : 'bar-average'; }
}
