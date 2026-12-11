import { AfterViewInit, Component, DestroyRef, OnInit, ViewChild, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, debounceTime, distinctUntilChanged } from 'rxjs';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatTableModule, MatTableDataSource } from '@angular/material/table';
import { MatPaginator, MatPaginatorModule } from '@angular/material/paginator';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { EventoProduto, SaasAdminHttpService } from '../../../services/super-admin/saas-admin-http.service';

interface TypeBar { event: string; label: string; count: number; percent: number; }

const CORES: Record<string, { color: string; bg: string }> = {
  AI_USED: { color: '#00796b', bg: '#e0f2f1' }, PLAN_VIEWED: { color: '#1565c0', bg: '#e3f2fd' },
  DOCUMENT_GENERATED: { color: '#00838f', bg: '#e0f7fa' }, PRODUCT_CREATED: { color: '#6a1b9a', bg: '#f3e5f5' },
  CUSTOMER_CREATED: { color: '#5e35b1', bg: '#ede7f6' }, EXPORT_CREATED: { color: '#2e7d32', bg: '#e8f5e9' },
  FIRST_EXPORT_CREATED: { color: '#1b5e20', bg: '#c8e6c9' }, SIGNUP_STARTED: { color: '#0277bd', bg: '#e1f5fe' },
  SIGNUP_COMPLETED: { color: '#0277bd', bg: '#e1f5fe' }, CHECKOUT_STARTED: { color: '#ef6c00', bg: '#fff3e0' },
  CHECKOUT_COMPLETED: { color: '#2e7d32', bg: '#e8f5e9' }, ONBOARDING_STARTED: { color: '#ad1457', bg: '#fce4ec' }
};

/** Eventos de Produto cross-tenant sobre /bff/super-admin/eventos-produto. Sem mock. */
@Component({
  selector: 'app-product-events',
  standalone: true,
  imports: [
    CommonModule, FormsModule, MatCardModule, MatIconModule, MatButtonModule, MatTableModule, MatPaginatorModule,
    MatFormFieldModule, MatInputModule, MatSelectModule, MatProgressBarModule
  ],
  templateUrl: './product-events.component.html',
  styleUrls: ['./product-events.component.scss']
})
export class ProductEventsComponent implements OnInit, AfterViewInit {
  private http = inject(SaasAdminHttpService);
  private destroyRef = inject(DestroyRef);
  @ViewChild(MatPaginator) paginator!: MatPaginator;

  readonly limite = 500;
  dias = 30;
  isLoading = false;
  carregandoFluxo = false;
  erro: string | null = null;
  totalEvents = 0;
  topEventLabel = '—';
  activeTenants = 0;
  firstExportCount = 0;
  typeBars: TypeBar[] = [];
  eventOptions: { evento: string; rotulo: string }[] = [];
  displayedColumns = ['occurredAt', 'company', 'event', 'properties', 'userId'];
  dataSource = new MatTableDataSource<EventoProduto>([]);
  searchTerm = '';
  eventFilter = 'ALL';
  readonly buscar$ = new Subject<string>();

  ngOnInit(): void {
    this.http.tiposEvento().subscribe({ next: (t) => (this.eventOptions = t), error: () => (this.eventOptions = []) });
    this.buscar$.pipe(debounceTime(350), distinctUntilChanged(), takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.carregarFluxo());
    this.load();
  }

  ngAfterViewInit(): void { this.dataSource.paginator = this.paginator; }

  load(): void {
    this.isLoading = true;
    this.erro = null;
    this.http.eventosResumo(this.dias).subscribe({
      next: (r) => {
        this.totalEvents = r.total;
        this.topEventLabel = r.maisFrequenteRotulo ?? '—';
        this.activeTenants = r.tenantsAtivos;
        this.firstExportCount = r.primeirasExportacoes;
        const max = Math.max(...r.porTipo.map((t) => t.total), 1);
        this.typeBars = r.porTipo.map((t) => ({ event: t.evento, label: t.rotulo, count: t.total, percent: Math.round((t.total / max) * 100) }));
        this.isLoading = false;
      },
      error: (e: Error) => { this.erro = e.message; this.isLoading = false; }
    });
    this.carregarFluxo();
  }

  carregarFluxo(): void {
    this.carregandoFluxo = true;
    const tipo = this.eventFilter === 'ALL' ? null : this.eventFilter;
    this.http.eventos(this.dias, tipo, this.searchTerm.trim() || null).subscribe({
      next: (l) => {
        this.dataSource.data = l;
        this.paginator?.firstPage();
        this.carregandoFluxo = false;
      },
      error: (e: Error) => { this.erro = e.message; this.carregandoFluxo = false; }
    });
  }

  trackByEvent(_: number, b: TypeBar): string { return b.event; }
  formatNumber(n: number): string { return new Intl.NumberFormat('pt-BR').format(n || 0); }
  eventView(event: string): { color: string; bg: string } { return CORES[event] ?? { color: '#616161', bg: '#f5f5f5' }; }
}
