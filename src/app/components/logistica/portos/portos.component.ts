import { Component, DestroyRef, ElementRef, OnInit, ViewChild, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { debounceTime, distinctUntilChanged } from 'rxjs';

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

import { PortosHttpService, portoErrorMessage } from '../../../services/logistics/portos-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { AuthProfileService } from '../../../../services/authProfileService';
import { Indicador } from '../../../../types/indicador';
import {
  CongestionLevel,
  OperationalStatus,
  PortType,
  PortoDetalhe,
  PortoFiltros,
  PortoKpis,
  PortoListaItem,
} from '../../../../types/portos';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { PortoDetalheComponent, PortoDetalheResult } from './porto-detalhe/porto-detalhe.component';
import { PortoFormDialogComponent } from './porto-form-dialog/porto-form-dialog.component';
import { PortoSimulacaoComponent } from './porto-simulacao/porto-simulacao.component';

const TELA = 'logistica/portos';

@Component({
  selector: 'app-portos',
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
    RefAutocompleteComponent,
    PortoSimulacaoComponent,
  ],
  templateUrl: './portos.component.html',
  styleUrls: ['./portos.component.scss'],
})
export class PortosComponent implements OnInit {
  private readonly svc = inject(PortosHttpService);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly auth = inject(AuthProfileService);
  private readonly destroyRef = inject(DestroyRef);

  @ViewChild('simulacaoAnchor') simulacaoAnchor?: ElementRef<HTMLElement>;

  readonly kpis = signal<PortoKpis | null>(null);
  readonly kpisErro = signal<string | null>(null);
  readonly itens = signal<PortoListaItem[]>([]);
  readonly total = signal(0);
  readonly carregando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly exportando = signal(false);
  readonly mostrarSimulacao = signal(false);
  readonly paises = signal<RefOption[]>([]);

  page = 0;
  size = 10;
  readonly pageSizes = [10, 25, 50];

  readonly displayedColumns = ['name', 'unLocode', 'country', 'portType', 'operationalStatus', 'congestionLevel', 'logisticsScore', 'actions'];

  readonly portTypes: PortType[] = ['MARÍTIMO', 'FLUVIAL', 'AÉREO', 'FERROVIÁRIO', 'MULTIMODAL'];
  readonly statuses: OperationalStatus[] = ['OPERACIONAL', 'PARCIAL', 'CONGESTIONADO', 'INOPERANTE', 'MANUTENÇÃO'];
  readonly congestionLevels: CongestionLevel[] = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'];

  readonly filterForm = new FormGroup({
    q: new FormControl<string>('', { nonNullable: true }),
    country: new FormControl<string>('', { nonNullable: true }),
    portType: new FormControl<PortType | ''>('', { nonNullable: true }),
    operationalStatus: new FormControl<OperationalStatus | ''>('', { nonNullable: true }),
    congestionLevel: new FormControl<CongestionLevel | ''>('', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.svc.paises().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => this.paises.set(l ?? []),
      error: () => this.paises.set([]),
    });

    this.carregarKpis();
    this.carregarLista();

    this.filterForm.valueChanges
      .pipe(debounceTime(300), distinctUntilChanged((a, b) => JSON.stringify(a) === JSON.stringify(b)), takeUntilDestroyed(this.destroyRef))
      .subscribe(() => {
        this.page = 0;
        this.carregarKpis();
        this.carregarLista();
      });
  }

  // --- Permissões ---

  get podeCriar(): boolean { return this.permitido('create'); }
  get podeEditar(): boolean { return this.permitido('edit'); }

  private permitido(acao: 'create' | 'edit'): boolean {
    return this.auth.can(this.auth.routeToScreenId(TELA), acao);
  }

  // --- Dados ---

  private filtros(paginar: boolean): PortoFiltros {
    const v = this.filterForm.getRawValue();
    const f: PortoFiltros = {};
    if (v.q.trim()) f.q = v.q.trim();
    if (v.country) f.country = v.country;
    if (v.portType) f.portType = v.portType;
    if (v.operationalStatus) f.operationalStatus = v.operationalStatus;
    if (v.congestionLevel) f.congestionLevel = v.congestionLevel;
    if (paginar) {
      f.page = this.page;
      f.size = this.size;
    }
    return f;
  }

  carregarKpis(): void {
    this.svc.kpis(this.filtros(false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (k) => { this.kpis.set(k); this.kpisErro.set(null); },
      error: (e) => { this.kpis.set(null); this.kpisErro.set(portoErrorMessage(e, 'Não foi possível carregar os indicadores de Portos.')); },
    });
  }

  carregarLista(): void {
    this.carregando.set(true);
    this.erro.set(null);
    this.svc.listar(this.filtros(true)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => {
        this.itens.set(r.items ?? []);
        this.total.set(r.total ?? 0);
        this.carregando.set(false);
      },
      error: (e) => {
        this.itens.set([]);
        this.total.set(0);
        this.erro.set(portoErrorMessage(e, 'Não foi possível carregar a lista de portos.'));
        this.carregando.set(false);
      },
    });
  }

  onPage(e: PageEvent): void {
    this.page = e.pageIndex;
    this.size = e.pageSize;
    this.carregarLista();
  }

  get temFiltros(): boolean {
    return Object.keys(this.filtros(false)).length > 0;
  }

  limparFiltros(): void {
    const vazio = { q: '', country: '', portType: '', operationalStatus: '', congestionLevel: '' } as const;
    this.page = 0;
    this.filterForm.reset(vazio, { emitEvent: false });
    this.carregarKpis();
    this.carregarLista();
  }

  // --- Ações ---

  novoPorto(): void {
    this.abrirFormulario();
  }

  verDetalhe(p: PortoListaItem): void {
    this.dialog
      .open<PortoDetalheComponent, { portId: string; canEdit: boolean }, PortoDetalheResult>(PortoDetalheComponent, {
        data: { portId: p.id, canEdit: this.podeEditar },
        width: '960px',
        maxWidth: '95vw',
      })
      .afterClosed()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((r) => {
        if (r === 'editar') this.editar(p);
      });
  }

  editar(p: PortoListaItem): void {
    this.svc.obter(p.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (porto) => this.abrirFormulario(porto),
      error: (e) => this.snack.open(portoErrorMessage(e, 'Não foi possível carregar o porto para edição.'), 'Fechar', { duration: 6000 }),
    });
  }

  private abrirFormulario(porto?: PortoDetalhe): void {
    this.dialog
      .open<PortoFormDialogComponent, { porto?: PortoDetalhe }, PortoDetalhe>(PortoFormDialogComponent, {
        data: { porto },
        width: '900px',
        maxWidth: '95vw',
      })
      .afterClosed()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((salvo) => {
        if (salvo) {
          this.carregarKpis();
          this.carregarLista();
        }
      });
  }

  simular(): void {
    this.mostrarSimulacao.set(true);
    setTimeout(() => this.simulacaoAnchor?.nativeElement.scrollIntoView({ behavior: 'smooth', block: 'start' }), 0);
  }

  exportarPdf(): void {
    if (this.carregando() || this.exportando()) return;
    this.exportando.set(true);
    this.svc.relatorioPdf(this.filtros(false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (blob) => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = 'portos.pdf';
        a.click();
        URL.revokeObjectURL(url);
        this.exportando.set(false);
      },
      error: (e) => {
        this.exportando.set(false);
        this.snack.open(portoErrorMessage(e, 'Não foi possível gerar o relatório em PDF.'), 'Fechar', { duration: 6000 });
      },
    });
  }

  // --- Apresentação ---

  /** Valor do Indicador ou "Sem dados". */
  ind<T>(i: Indicador<T> | null | undefined, fmt: (v: T) => string = (v) => String(v)): string {
    if (!i || i.semDados || i.valor === null || i.valor === undefined) return 'Sem dados';
    return fmt(i.valor);
  }

  scoreFmt = (v: number): string => v.toLocaleString('pt-BR', { maximumFractionDigits: 1 });

  scoreValor(i: Indicador<number> | null | undefined): number {
    return !i || i.semDados || i.valor === null || i.valor === undefined ? 0 : i.valor;
  }

  getStatusClass(status: OperationalStatus): string {
    const map: Record<OperationalStatus, string> = {
      'OPERACIONAL': 'status-operacional',
      'PARCIAL': 'status-parcial',
      'CONGESTIONADO': 'status-congestionado',
      'INOPERANTE': 'status-inoperante',
      'MANUTENÇÃO': 'status-manutencao',
    };
    return map[status] || '';
  }

  getCongestionClass(level: CongestionLevel | null | undefined): string {
    const map: Record<CongestionLevel, string> = {
      LOW: 'congestion-low',
      MEDIUM: 'congestion-medium',
      HIGH: 'congestion-high',
      CRITICAL: 'congestion-critical',
    };
    return level ? map[level] || '' : '';
  }

  getCongestionLabel(level: CongestionLevel): string {
    const map: Record<CongestionLevel, string> = { LOW: 'Baixo', MEDIUM: 'Moderado', HIGH: 'Alto', CRITICAL: 'Crítico' };
    return map[level] || level;
  }
}
