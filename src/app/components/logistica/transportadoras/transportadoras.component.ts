import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { CommonModule, DecimalPipe } from '@angular/common';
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

import {
  TransportadorasHttpService, mensagemErroTransportadora
} from '../../../services/logistics/transportadoras-http.service';
import { Indicador } from '../../../../types/indicador';
import {
  CarrierStatus, ModalType, TransportadoraCadastrais, TransportadoraKpis, TransportadoraListaItem, TransportadoraListaParams
} from '../../../../types/transportadoras';
import { Estado } from '../../../../types/localidade';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { maskCnpj } from '../../../shared/directives/input-mask.functions';

import { TransportadoraDetalheComponent } from './transportadora-detalhe/transportadora-detalhe.component';
import {
  MODAIS_TRANSPORTADORA, STATUS_TRANSPORTADORA, TransportadoraFormDialogNovoComponent
} from './transportadora-form-dialog-novo/transportadora-form-dialog-novo.component';
import { TransportadoraSimulacaoComponent } from './transportadora-simulacao/transportadora-simulacao.component';

@Component({
  selector: 'app-transportadoras',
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
    TransportadoraSimulacaoComponent
  ],
  providers: [DecimalPipe],
  templateUrl: './transportadoras.component.html',
  styleUrls: ['./transportadoras.component.scss']
})
export class TransportadorasComponent implements OnInit {
  private readonly svc = inject(TransportadorasHttpService);
  private readonly fb = inject(FormBuilder);
  private readonly snackBar = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  private readonly decimal = inject(DecimalPipe);
  private readonly destroyRef = inject(DestroyRef);

  private readonly recarregar$ = new Subject<void>();

  items: TransportadoraListaItem[] = [];
  kpis: TransportadoraKpis | null = null;
  total = 0;
  page = 0;
  size = 10;
  readonly pageSizeOptions = [10, 25, 50];

  isLoading = false;
  loadingKpis = false;
  exportando = false;
  erro = '';
  erroKpis = '';
  isSimulationExpanded = false;

  readonly modals: ModalType[] = MODAIS_TRANSPORTADORA;
  readonly statuses: CarrierStatus[] = STATUS_TRANSPORTADORA;
  states: Estado[] = [];

  readonly displayedColumns: string[] = [
    'razaoSocial', 'cnpj', 'modalPrincipal', 'state', 'status', 'score', 'sla', 'custoPorTonelada', 'actions'
  ];

  readonly filterForm = this.fb.group({
    searchText: this.fb.nonNullable.control(''),
    modalPrincipal: this.fb.nonNullable.control<ModalType | ''>(''),
    status: this.fb.nonNullable.control<CarrierStatus | ''>(''),
    state: this.fb.nonNullable.control(''),
    minScore: this.fb.control<number | null>(null),
    maxCostPerTon: this.fb.control<number | null>(null)
  });

  ngOnInit(): void {
    this.svc.estados().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => (this.states = l ?? []),
      error: () => (this.states = [])
    });

    // switchMap descarta respostas antigas quando os filtros mudam rapidamente.
    this.recarregar$
      .pipe(
        switchMap(() => {
          this.isLoading = true;
          this.erro = '';
          return this.svc.listar(this.params(true)).pipe(
            map((r) => ({ ok: true as const, r })),
            catchError((e: unknown) => of({ ok: false as const, e })),
            finalize(() => (this.isLoading = false))
          );
        }),
        takeUntilDestroyed(this.destroyRef)
      )
      .subscribe((res) => {
        if (res.ok) {
          this.items = res.r.items ?? [];
          this.total = res.r.totalElements ?? 0;
        } else {
          this.items = [];
          this.total = 0;
          this.erro = mensagemErroTransportadora(res.e);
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

  private params(paginar: boolean): TransportadoraListaParams {
    const v = this.filterForm.getRawValue();
    const p: TransportadoraListaParams = {};
    if (v.searchText.trim()) p.q = v.searchText.trim();
    if (v.modalPrincipal) p.modalPrincipal = v.modalPrincipal;
    if (v.status) p.status = v.status;
    if (v.state) p.state = v.state;
    if (v.minScore !== null && v.minScore !== undefined && String(v.minScore) !== '') p.minScore = Number(v.minScore);
    if (v.maxCostPerTon !== null && v.maxCostPerTon !== undefined && String(v.maxCostPerTon) !== '') {
      p.maxCostPerTon = Number(v.maxCostPerTon);
    }
    if (paginar) {
      p.page = this.page;
      p.size = this.size;
    }
    return p;
  }

  /** Recarrega lista e KPIs com os filtros atuais. */
  carregarTudo(): void {
    this.recarregar$.next();
    this.carregarKpis();
  }

  loadTransportadoras(): void {
    this.recarregar$.next();
  }

  private carregarKpis(): void {
    this.loadingKpis = true;
    this.erroKpis = '';
    this.svc.kpis(this.params(false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (k) => { this.kpis = k; this.loadingKpis = false; },
      error: (e: unknown) => {
        this.kpis = null;
        this.erroKpis = mensagemErroTransportadora(e);
        this.loadingKpis = false;
      }
    });
  }

  onPage(e: PageEvent): void {
    this.page = e.pageIndex;
    this.size = e.pageSize;
    this.loadTransportadoras();
  }

  clearFilters(): void {
    this.filterForm.reset({
      searchText: '', modalPrincipal: '', status: '', state: '', minScore: null, maxCostPerTon: null
    }, { emitEvent: false });
    this.page = 0;
    this.carregarTudo();
  }

  selectTransportadora(t: TransportadoraListaItem): void {
    this.dialog.open(TransportadoraDetalheComponent, {
      data: { id: t.id },
      width: '1100px',
      maxWidth: '95vw',
      maxHeight: '90vh',
      autoFocus: false
    });
  }

  createTransportadora(): void {
    this.abrirFormulario(null);
  }

  editTransportadora(t: TransportadoraListaItem): void {
    // A lista não traz todos os campos nem a versão: busca o cadastro atual.
    this.svc.detalhe(t.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => this.abrirFormulario(d.cadastrais),
      error: (e: unknown) => this.snackBar.open(mensagemErroTransportadora(e), 'Fechar', { duration: 5000 })
    });
  }

  private abrirFormulario(transportadora: TransportadoraCadastrais | null): void {
    const ref = this.dialog.open(TransportadoraFormDialogNovoComponent, {
      data: { transportadora },
      width: '760px',
      maxWidth: '95vw',
      maxHeight: '90vh',
      autoFocus: false
    });
    ref.afterClosed().pipe(takeUntilDestroyed(this.destroyRef)).subscribe((salvo) => {
      if (salvo) this.carregarTudo();
    });
  }

  exportPDF(): void {
    if (this.exportando || this.isLoading) return;
    this.exportando = true;
    this.svc.relatorioPdf(this.params(false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (blob) => {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = 'transportadoras.pdf';
        a.click();
        URL.revokeObjectURL(url);
        this.exportando = false;
      },
      error: (e: unknown) => {
        this.exportando = false;
        this.snackBar.open(mensagemErroTransportadora(e), 'Fechar', { duration: 5000 });
      }
    });
  }

  // ===== Helpers de template =====

  formatCnpj(v: string | null | undefined): string {
    return maskCnpj((v ?? '').replace(/\D+/g, ''));
  }

  /** Indicador sem dados vira "Sem dados"; o motivo fica no tooltip. */
  ind(i: Indicador<number> | null | undefined, fmt = '1.0-1', prefixo = '', sufixo = ''): string {
    if (!i || i.semDados || i.valor === null || i.valor === undefined) return 'Sem dados';
    return `${prefixo}${this.decimal.transform(i.valor, fmt, 'pt-BR') ?? ''}${sufixo}`;
  }

  motivo(i: Indicador<number> | null | undefined): string {
    return i && i.semDados ? (i.motivo ?? '') : '';
  }

  temValor(i: Indicador<number> | null | undefined): boolean {
    return !!i && !i.semDados && i.valor !== null && i.valor !== undefined;
  }

  getModalClass(modal: ModalType): string {
    const map: Record<ModalType, string> = {
      'RODOVIÁRIO': 'modal-rodoviario',
      'FERROVIÁRIO': 'modal-ferroviario',
      'MARÍTIMO': 'modal-maritimo',
      'FLUVIAL': 'modal-fluvial',
      'AÉREO': 'modal-aereo',
      'MULTIMODAL': 'modal-multimodal'
    };
    return map[modal] || '';
  }

  getStatusClass(status: CarrierStatus): string {
    const map: Record<CarrierStatus, string> = {
      'ATIVA': 'status-ativa',
      'INATIVA': 'status-inativa',
      'SUSPENSA': 'status-suspensa',
      'HOMOLOGAÇÃO': 'status-homologacao'
    };
    return map[status] || '';
  }
}
