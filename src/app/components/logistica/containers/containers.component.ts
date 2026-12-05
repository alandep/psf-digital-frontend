import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { Subscription, debounceTime, distinctUntilChanged } from 'rxjs';

import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSortModule, Sort } from '@angular/material/sort';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatChipsModule } from '@angular/material/chips';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';

import { ContainersHttpService, containerErrorMessage } from '../../../services/logistics/containers-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { AuthProfileService } from '../../../../services/authProfileService';
import {
  CONTAINER_SIZE_VALUES,
  CONTAINER_STATUS_LABELS,
  CONTAINER_STATUS_VALUES,
  ContainerFiltros,
  ContainerResumo,
  ContainerResumoLista,
  ContainerSize,
  ContainerStatus,
  EQUIPMENT_TYPE_VALUES,
  EquipmentType,
} from '../../../../types/containers';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { saveBlob } from '../../../shared/utils/file-download';

const TELA = 'logistica/containers';

/** Rótulos pt-BR dos tipos de equipamento (valores do contrato). */
export const EQUIPMENT_TYPE_LABELS: Record<EquipmentType, string> = {
  DRY: 'Dry',
  REEFER: 'Reefer',
  OPEN_TOP: 'Open Top',
  FLAT_RACK: 'Flat Rack',
  TANK: 'Tank',
};

/** Coluna da tabela => chave de ordenação do servidor (contrato: numero, status, freeDays, updatedAt). */
const SORT_KEYS: Record<string, string> = {
  containerNumber: 'numero',
  status: 'status',
  freeDaysRemaining: 'freeDays',
};

@Component({
  selector: 'app-containers',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatCardModule,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    MatPaginatorModule,
    MatSortModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatChipsModule,
    MatSnackBarModule,
    MatProgressBarModule,
    MatTooltipModule,
    MatDialogModule,
    HasPermissionDirective,
    RefAutocompleteComponent,
  ],
  templateUrl: './containers.component.html',
  styleUrls: ['./containers.component.scss'],
})
export class ContainersComponent implements OnInit {
  private readonly svc = inject(ContainersHttpService);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly auth = inject(AuthProfileService);
  private readonly destroyRef = inject(DestroyRef);

  readonly resumo = signal<ContainerResumoLista | null>(null);
  readonly resumoErro = signal<string | null>(null);
  readonly itens = signal<ContainerResumo[]>([]);
  readonly total = signal(0);
  readonly carregando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly exportando = signal(false);
  readonly navios = signal<RefOption[]>([]);
  readonly statusAtivo = signal<ContainerStatus | ''>('');

  page = 0;
  size = 10;
  sort = '';
  readonly pageSizes = [10, 25, 50, 100];

  readonly displayedColumns = [
    'containerNumber', 'size', 'type', 'status', 'currentLocation', 'vessel', 'bookingRef', 'freeDaysRemaining', 'actions',
  ];
  readonly sizes: readonly ContainerSize[] = CONTAINER_SIZE_VALUES;
  readonly types: readonly EquipmentType[] = EQUIPMENT_TYPE_VALUES;
  readonly statusChips: readonly ContainerStatus[] = CONTAINER_STATUS_VALUES;

  readonly filterForm = new FormGroup({
    q: new FormControl<string>('', { nonNullable: true }),
    tamanho: new FormControl<ContainerSize | ''>('', { nonNullable: true }),
    tipo: new FormControl<EquipmentType | ''>('', { nonNullable: true }),
    navioId: new FormControl<string>('', { nonNullable: true }),
  });

  private listaSub?: Subscription;
  private resumoSub?: Subscription;

  ngOnInit(): void {
    this.svc.opcoesRef('navios').pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => this.navios.set(l),
      error: () => this.navios.set([]),
    });

    this.recarregar();

    this.filterForm.valueChanges
      .pipe(debounceTime(300), distinctUntilChanged((a, b) => JSON.stringify(a) === JSON.stringify(b)), takeUntilDestroyed(this.destroyRef))
      .subscribe(() => {
        this.page = 0;
        this.recarregar();
      });
  }

  // --- Permissões ---

  get podeEditar(): boolean {
    return this.auth.can(this.auth.routeToScreenId(TELA), 'edit');
  }

  // --- Dados ---

  private filtros(opts: { paginar: boolean }): ContainerFiltros {
    const v = this.filterForm.getRawValue();
    const f: ContainerFiltros = {};
    if (v.q.trim()) f.q = v.q.trim();
    if (v.tamanho) f.tamanho = v.tamanho;
    if (v.tipo) f.tipo = v.tipo;
    if (v.navioId) f.navioId = v.navioId;
    const status = this.statusAtivo();
    if (status) f.status = status;
    if (this.sort) f.sort = this.sort;
    if (opts.paginar) {
      f.page = this.page;
      f.size = this.size;
    }
    return f;
  }

  recarregar(): void {
    this.carregarResumo();
    this.carregarLista();
  }

  carregarResumo(): void {
    this.resumoSub?.unsubscribe();
    this.resumoSub = this.svc.resumo(this.filtros({ paginar: false })).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => { this.resumo.set(r); this.resumoErro.set(null); },
      error: (e) => {
        this.resumo.set(null);
        this.resumoErro.set(containerErrorMessage(e, 'Não foi possível carregar os indicadores de Containers.'));
      },
    });
  }

  carregarLista(): void {
    this.listaSub?.unsubscribe();
    this.carregando.set(true);
    this.erro.set(null);
    this.listaSub = this.svc.listar(this.filtros({ paginar: true })).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => {
        this.itens.set(r.content ?? []);
        this.total.set(r.totalElements ?? 0);
        this.carregando.set(false);
      },
      error: (e) => {
        this.itens.set([]);
        this.total.set(0);
        this.erro.set(containerErrorMessage(e, 'Não foi possível carregar a lista de containers.'));
        this.carregando.set(false);
      },
    });
  }

  onPage(e: PageEvent): void {
    this.page = e.pageIndex;
    this.size = e.pageSize;
    this.carregarLista();
  }

  onSort(s: Sort): void {
    const key = SORT_KEYS[s.active];
    this.sort = key && s.direction ? `${key},${s.direction}` : '';
    this.page = 0;
    this.carregarLista();
  }

  /** Chip de status: recarrega a lista com o status; as contagens vêm do servidor. */
  filtrarPorStatus(status: ContainerStatus | ''): void {
    this.statusAtivo.set(status);
    this.page = 0;
    this.carregarLista();
  }

  get temFiltros(): boolean {
    const v = this.filterForm.getRawValue();
    return !!(v.q.trim() || v.tamanho || v.tipo || v.navioId || this.statusAtivo());
  }

  limparFiltros(): void {
    this.page = 0;
    this.statusAtivo.set('');
    this.filterForm.reset({ q: '', tamanho: '', tipo: '', navioId: '' }, { emitEvent: false });
    this.recarregar();
  }

  // --- Ações ---

  verDetalhe(c: ContainerResumo): void {
    import('./container-detail-dialog/container-detail-dialog.component').then((m) => {
      this.dialog
        .open(m.ContainerDetailDialogComponent, {
          width: '900px',
          maxWidth: '95vw',
          panelClass: 'container-detail-panel',
          data: { containerId: c.id, canEdit: this.podeEditar },
        })
        .afterClosed()
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe((alterado: boolean | undefined) => {
          if (alterado) this.recarregar();
        });
    });
  }

  novoContainer(): void {
    import('../dialogs/novo-container-dialog.component').then((m) => {
      this.dialog
        .open(m.NovoContainerDialogComponent, { width: '960px', maxWidth: '95vw', panelClass: 'novo-usuario-panel' })
        .afterClosed()
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe((criado) => {
          if (criado) {
            this.snack.open('Container adicionado com sucesso!', 'OK', { duration: 3000 });
            this.recarregar();
          }
        });
    });
  }

  exportarCsv(): void {
    this.exportar('csv');
  }

  exportarPdf(): void {
    this.exportar('pdf');
  }

  /** CSV/PDF gerados no servidor com os filtros atuais (todas as páginas). */
  private exportar(formato: 'csv' | 'pdf'): void {
    if (this.carregando() || this.exportando()) return;
    this.exportando.set(true);
    const f = this.filtros({ paginar: false });
    const req = formato === 'csv' ? this.svc.relatorioCsv(f) : this.svc.relatorioPdf(f);
    req.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (blob) => {
        saveBlob(blob, `containers.${formato}`);
        this.exportando.set(false);
      },
      error: (e) => {
        this.exportando.set(false);
        this.snack.open(
          containerErrorMessage(e, `Não foi possível gerar o relatório em ${formato.toUpperCase()}.`),
          'Fechar',
          { duration: 6000 },
        );
      },
    });
  }

  // --- Apresentação ---

  contagem(status: ContainerStatus | ''): number | null {
    const r = this.resumo();
    if (!r) return null;
    return status === '' ? r.chips.todos : (r.chips.porStatus?.[status] ?? 0);
  }

  getRowClass(c: ContainerResumo): string {
    return c.demurrageRisk ? 'row-demurrage-critical' : '';
  }

  getStatusLabel(status: ContainerStatus): string {
    return CONTAINER_STATUS_LABELS[status] ?? status;
  }

  getStatusColor(status: ContainerStatus): string {
    const map: Record<ContainerStatus, string> = {
      RESERVADO: 'status-booked',
      GATE_IN: 'status-gatein',
      CARREGADO: 'status-loaded',
      EM_TRANSITO: 'status-transit',
      CHEGOU: 'status-arrived',
      GATE_OUT: 'status-gateout',
      DEVOLVIDO: 'status-returned',
      RETIDO: 'status-detained',
    };
    return map[status] ?? '';
  }

  getTypeLabel(type: EquipmentType | undefined): string {
    return type ? (EQUIPMENT_TYPE_LABELS[type] ?? type) : 'Sem dados';
  }

  formatCurrency(value: number): string {
    return new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'USD' }).format(value);
  }

  dwellTexto(v: number | undefined): string {
    return v === undefined || v === null ? 'Sem dados' : `${v.toLocaleString('pt-BR', { minimumFractionDigits: 1, maximumFractionDigits: 1 })} dias`;
  }
}
