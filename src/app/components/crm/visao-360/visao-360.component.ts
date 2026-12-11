import { ActivatedRoute } from '@angular/router';
import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, OnInit, ViewChild, inject, signal } from '@angular/core';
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
import { MatMenuModule } from '@angular/material/menu';
import { MatPaginator, MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatSort, MatSortModule } from '@angular/material/sort';
import { MatTableDataSource, MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  Cliente360, Clientes360Filtro, Clientes360HttpService, Clientes360Kpis, SEGMENTO_LABEL, Segmento, mensagemErroClientes,
} from '../../../services/crm/clientes-360-http.service';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';
import { RegulamentacoesHttpService } from '../../../services/compliance/regulamentacoes-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { NovoClienteDialogComponent } from '../dialogs/novo-cliente-dialog.component';
import { CustomerDetailDialogComponent } from './customer-detail-dialog/customer-detail-dialog.component';

/** Clientes — Visão 360 sobre o BFF real (cadastro único de clientes das exportações). Sem mocks. */
@Component({
  selector: 'app-visao-360',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, ReactiveFormsModule, MatButtonModule, MatCardModule, MatDialogModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatMenuModule, MatPaginatorModule, MatProgressBarModule, MatSelectModule, MatSnackBarModule, MatSortModule,
    MatTableModule, MatTooltipModule, RefAutocompleteComponent, HasPermissionDirective],
  templateUrl: './visao-360.component.html',
  styleUrls: ['./visao-360.component.scss', './visao-360.integracao.scss'],
})
export class Visao360Component implements OnInit, AfterViewInit {
  private readonly svc = inject(Clientes360HttpService);
  private readonly refs = inject(RegulamentacoesHttpService);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);
  private readonly route = inject(ActivatedRoute);
  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  readonly colunas = ['razaoSocial', 'nomeFantasia', 'documento', 'pais', 'segmento', 'contatoNome', 'receitaUsd',
    'exportacoesAtivas', 'scoreRisco', 'ultimaInteracao'];
  readonly segmentos = (Object.keys(SEGMENTO_LABEL) as Segmento[]).map((v) => ({ value: v, label: SEGMENTO_LABEL[v] }));
  readonly dataSource = new MatTableDataSource<Cliente360>([]);
  readonly kpis = signal<Clientes360Kpis | null>(null);
  readonly paises = signal<RefOption[]>([]);
  readonly total = signal(0);
  readonly carregando = signal(true);
  readonly erro = signal<string | null>(null);

  readonly filtros = new FormGroup({
    q: new FormControl('', { nonNullable: true }),
    pais: new FormControl('', { nonNullable: true }),
    segmento: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.refs.paises().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => this.paises.set(l), error: () => undefined });
    const q = this.route.snapshot.queryParamMap.get('q');
    if (q) this.filtros.controls.q.setValue(q.slice(0, 120), { emitEvent: false });
    this.filtros.valueChanges.pipe(debounceTime(350), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar());
    this.carregar();
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
  }

  private filtro(): Clientes360Filtro { return this.filtros.getRawValue(); }

  carregar(): void {
    this.carregando.set(true);
    this.svc.kpis(this.filtro()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (k) => this.kpis.set(k), error: () => undefined });
    this.svc.listar(this.filtro()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.dataSource.data = l; this.total.set(l.length); this.carregando.set(false); this.erro.set(null); },
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroClientes(e)); },
    });
  }

  limpar(): void { this.filtros.reset(); }

  novo(): void {
    this.dialog.open(NovoClienteDialogComponent, { width: '820px', maxWidth: '96vw', maxHeight: '94vh', autoFocus: false })
      .afterClosed().subscribe((d) => { if (d) { this.snack.open('Cliente cadastrado.', 'OK', { duration: 3000 }); this.carregar(); } });
  }

  abrir(c: Cliente360): void {
    this.dialog.open(CustomerDetailDialogComponent, { width: '960px', maxWidth: '96vw', maxHeight: '94vh', autoFocus: false, data: { id: c.id } })
      .afterClosed().subscribe((alterou) => { if (alterou) this.carregar(); });
  }

  exportar(tipo: 'csv' | 'pdf'): void {
    this.svc.relatorio(tipo, this.filtro()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (b) => baixarBlob(b, `clientes.${tipo}`), error: (e) => this.erro.set(mensagemErroClientes(e)),
    });
  }

  usd(v: number | null | undefined): string {
    return v === null || v === undefined ? '—' : v.toLocaleString('pt-BR', { style: 'currency', currency: 'USD' });
  }
  segmento(s?: Segmento | null): string { return s ? SEGMENTO_LABEL[s] : '—'; }
  classeSegmento(s?: Segmento | null): string { return s ? `seg-${s.toLowerCase()}` : ''; }
  documento(c: Cliente360): string {
    const d = (c.documento ?? '').replace(/\D/g, '');
    if (c.paisCodigo === 'BR' && d.length === 14) return d.replace(/^(\d{2})(\d{3})(\d{3})(\d{4})(\d{2})$/, '$1.$2.$3/$4-$5');
    if (c.paisCodigo === 'BR' && d.length === 11) return d.replace(/^(\d{3})(\d{3})(\d{3})(\d{2})$/, '$1.$2.$3-$4');
    return c.documento ?? '—';
  }
}
