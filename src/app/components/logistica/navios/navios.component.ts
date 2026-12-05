import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, debounceTime, switchMap, of, catchError, map, finalize } from 'rxjs';

import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';

import { NaviosHttpService, mensagemErroNavio } from '../../../services/logistics/navios-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import {
  NAVIO_STATUS, NAVIO_STATUS_LABEL, NAVIO_TIPOS, NAVIO_TIPO_LABEL,
  NavioFiltro, NavioKpis, NavioResumo, NavioStatus, NavioTipo
} from '../../../../types/navios';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';

@Component({
  selector: 'app-navios',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatCardModule,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    MatPaginatorModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatSnackBarModule,
    MatProgressBarModule,
    MatTooltipModule,
    MatDialogModule,
    HasPermissionDirective,
    RefAutocompleteComponent
  ],
  templateUrl: './navios.component.html',
  styleUrls: ['./navios.component.scss']
})
export class NaviosComponent implements OnInit {
  private readonly svc = inject(NaviosHttpService);
  private readonly fb = inject(FormBuilder);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  private readonly destroyRef = inject(DestroyRef);

  private readonly recarregar$ = new Subject<void>();

  items: NavioResumo[] = [];
  kpis: NavioKpis | null = null;
  total = 0;
  page = 0;
  size = 10;
  readonly pageSizeOptions = [10, 25, 50, 100];

  isLoading = false;
  exportando = false;
  erro = '';
  erroKpis = '';

  readonly vesselTypes: readonly NavioTipo[] = NAVIO_TIPOS;
  readonly statuses: readonly NavioStatus[] = NAVIO_STATUS;
  flags: RefOption[] = [];

  readonly displayedColumns: string[] = [
    'vesselName', 'imoNumber', 'flag', 'vesselType', 'capacity', 'currentPort', 'eta', 'status', 'actions'
  ];

  readonly filterForm = this.fb.group({
    searchText: this.fb.nonNullable.control(''),
    vesselType: this.fb.nonNullable.control<NavioTipo | ''>(''),
    status: this.fb.nonNullable.control<NavioStatus | ''>(''),
    flag: this.fb.nonNullable.control('')
  });

  get temFiltros(): boolean {
    return Object.keys(this.filtro()).length > 0;
  }

  ngOnInit(): void {
    this.svc.paisesBandeira().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => (this.flags = l),
      error: () => (this.flags = [])
    });

    // switchMap descarta respostas antigas quando os filtros mudam rapidamente.
    this.recarregar$
      .pipe(
        switchMap(() => {
          this.isLoading = true;
          this.erro = '';
          return this.svc.listar(this.filtro(), this.page, this.size).pipe(
            map((r) => ({ ok: true as const, r })),
            catchError((e: unknown) => of({ ok: false as const, e })),
            finalize(() => (this.isLoading = false))
          );
        }),
        takeUntilDestroyed(this.destroyRef)
      )
      .subscribe((res) => {
        if (res.ok) {
          this.items = res.r.content ?? [];
          this.total = res.r.totalElements ?? 0;
        } else {
          this.items = [];
          this.total = 0;
          this.erro = mensagemErroNavio(res.e);
        }
        this.isLoading = false;
      });

    this.filterForm.valueChanges
      .pipe(debounceTime(300), takeUntilDestroyed(this.destroyRef))
      .subscribe(() => {
        this.page = 0;
        this.carregarTudo();
      });

    this.carregarTudo();
  }

  private filtro(): NavioFiltro {
    const v = this.filterForm.getRawValue();
    const f: NavioFiltro = {};
    if (v.searchText.trim()) f.q = v.searchText.trim();
    if (v.vesselType) f.tipo = v.vesselType;
    if (v.status) f.status = v.status;
    if (v.flag) f.bandeira = v.flag;
    return f;
  }

  /** Recarrega lista e KPIs com os filtros atuais. */
  carregarTudo(): void {
    this.recarregar$.next();
    this.carregarKpis();
  }

  carregarLista(): void {
    this.recarregar$.next();
  }

  carregarKpis(): void {
    this.erroKpis = '';
    this.svc.kpis(this.filtro()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (k) => (this.kpis = k),
      error: (e: unknown) => {
        this.kpis = null;
        this.erroKpis = mensagemErroNavio(e);
      }
    });
  }

  onPage(e: PageEvent): void {
    this.page = e.pageIndex;
    this.size = e.pageSize;
    this.carregarLista();
  }

  clearFilters(): void {
    this.filterForm.reset({ searchText: '', vesselType: '', status: '', flag: '' }, { emitEvent: false });
    this.page = 0;
    this.carregarTudo();
  }

  selectNavio(navio: NavioResumo): void {
    import('./navio-detail-dialog/navio-detail-dialog.component').then(m => {
      this.dialog.open(m.NavioDetailDialogComponent, {
        width: '820px',
        maxWidth: '95vw',
        maxHeight: '90vh',
        panelClass: 'navio-detail-panel',
        autoFocus: false,
        data: { id: navio.id }
      });
    });
  }

  openNovoNavioDialog(): void {
    import('../dialogs/novo-navio-dialog.component').then(m => {
      this.dialog.open(m.NovoNavioDialogComponent, {
        width: '700px',
        maxWidth: '95vw',
        maxHeight: '90vh',
        autoFocus: false,
        panelClass: 'novo-usuario-panel'
      }).afterClosed().pipe(takeUntilDestroyed(this.destroyRef)).subscribe((salvo?: { id: string }) => {
        if (!salvo) return;
        this.snackBar.open('Navio adicionado ao rastreamento!', 'OK', { duration: 3000 });
        this.carregarTudo();
        this.selectNavio({ id: salvo.id } as NavioResumo);
      });
    });
  }

  exportCSV(): void {
    this.baixar(this.svc.relatorioCsv(this.filtro()), 'navios.csv');
  }

  exportPDF(): void {
    this.baixar(this.svc.relatorioPdf(this.filtro()), 'navios.pdf');
  }

  private baixar(req: ReturnType<NaviosHttpService['relatorioCsv']>, nome: string): void {
    if (this.exportando || this.isLoading) return;
    this.exportando = true;
    req.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (blob) => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = nome;
        a.click();
        URL.revokeObjectURL(url);
        this.exportando = false;
      },
      error: (e: unknown) => {
        this.exportando = false;
        this.snackBar.open(mensagemErroNavio(e), 'Fechar', { duration: 5000 });
      }
    });
  }

  getRowClass(navio: NavioResumo): string {
    return navio.delayed ? 'row-delay-alert' : '';
  }

  getVesselTypeLabel(type: NavioTipo | null | undefined): string {
    return type ? NAVIO_TIPO_LABEL[type] ?? type : '—';
  }

  getStatusLabel(status: NavioStatus): string {
    return NAVIO_STATUS_LABEL[status] ?? status;
  }

  getStatusColor(status: NavioStatus): string {
    const map: Record<NavioStatus, string> = {
      EM_TRANSITO: 'status-transito',
      NO_PORTO: 'status-porto',
      SEM_VIAGEM: 'status-sem-viagem'
    };
    return map[status] || '';
  }

  getStatusIcon(status: NavioStatus): string {
    const map: Record<NavioStatus, string> = {
      EM_TRANSITO: 'sailing',
      NO_PORTO: 'anchor',
      SEM_VIAGEM: 'do_not_disturb_on'
    };
    return map[status] || 'directions_boat';
  }

  /** Datas do contrato chegam como aaaa-MM-dd; evita deslocar por fuso. */
  formatDate(date: string | null | undefined): string {
    if (!date) return '—';
    const [a, m, d] = date.substring(0, 10).split('-');
    return a && m && d ? `${d}/${m}/${a}` : '—';
  }

  formatNumber(value: number | null | undefined): string {
    return value === null || value === undefined ? '—' : new Intl.NumberFormat('pt-BR').format(value);
  }
}
