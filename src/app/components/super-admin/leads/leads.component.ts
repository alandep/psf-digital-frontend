import { AfterViewInit, Component, DestroyRef, OnInit, ViewChild, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, debounceTime, distinctUntilChanged } from 'rxjs';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule, MatTableDataSource } from '@angular/material/table';
import { MatPaginator, MatPaginatorModule } from '@angular/material/paginator';
import { MatSort, MatSortModule } from '@angular/material/sort';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import {
  CANAIS_LEAD, LeadStatus, LeadsKpis, STATUS_LEAD, SaasLead, SaasLeadsHttpService, rotuloCanal, rotuloOrigem
} from '../../../services/super-admin/saas-leads-http.service';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';
import { LeadDialogComponent } from './lead-dialog.component';
import { MotivoPerdaDialogComponent } from './motivo-perda-dialog.component';
import { AuthProfileService } from '../../../../services/authProfileService';

/** Leads (CRM do SaaS) sobre /bff/super-admin/leads: demonstrações do site, cadastros e inclusão manual. Sem mock. */
@Component({
  selector: 'app-leads',
  standalone: true,
  imports: [CommonModule, FormsModule, MatCardModule, MatButtonModule, MatIconModule, MatTableModule, MatPaginatorModule, MatSortModule,
    MatFormFieldModule, MatInputModule, MatSelectModule, MatMenuModule, MatTooltipModule, MatSnackBarModule, MatProgressBarModule,
    MatDialogModule],
  templateUrl: './leads.component.html',
  styleUrls: ['./leads.component.scss'],
})
export class LeadsComponent implements OnInit, AfterViewInit {
  private http = inject(SaasLeadsHttpService);
  private auth = inject(AuthProfileService);
  private snackBar = inject(MatSnackBar);
  private dialog = inject(MatDialog);
  private destroyRef = inject(DestroyRef);
  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  isLoading = false;
  erro: string | null = null;
  kpis: { total: number; novos: number; trial: number; clientes: number; perdidos: number } | null = null;
  displayedColumns = ['name', 'companyName', 'email', 'phone', 'source', 'origin', 'status', 'createdAt', 'actions'];
  dataSource = new MatTableDataSource<SaasLead>([]);
  searchTerm = '';
  statusFilter = 'ALL';
  canalFilter = 'ALL';
  sourceFilter = 'ALL';
  origens: string[] = [];
  readonly statusOptions = STATUS_LEAD;
  readonly canais = CANAIS_LEAD;
  readonly rotuloOrigem = rotuloOrigem;
  readonly rotuloCanal = rotuloCanal;
  readonly buscar$ = new Subject<string>();

  get podeCriar(): boolean { return this.auth.can('super-admin/leads', 'create'); }
  get podeEditar(): boolean { return this.auth.can('super-admin/leads', 'edit'); }

  ngOnInit(): void {
    this.buscar$.pipe(debounceTime(350), distinctUntilChanged(), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregarLista());
    this.load();
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
    this.dataSource.sortingDataAccessor = (l, col) => {
      switch (col) {
        case 'name': return l.nome.toLowerCase();
        case 'companyName': return (l.empresa ?? '').toLowerCase();
        case 'createdAt': return l.criadoEm;
        default: return '';
      }
    };
  }

  load(): void {
    this.http.kpis().subscribe({ next: (k) => this.aplicarKpis(k), error: (e: Error) => (this.erro = e.message) });
    this.carregarLista();
  }

  sincronizar(): void {
    this.isLoading = true;
    this.http.sincronizar().subscribe({
      next: (k) => { this.aplicarKpis(k); this.carregarLista(); this.snackBar.open('Leads sincronizados com demonstrações e cadastros', 'Fechar', { duration: 3000 }); },
      error: (e: Error) => { this.isLoading = false; this.snackBar.open(e.message, 'Fechar', { duration: 5000 }); }
    });
  }

  private aplicarKpis(k: LeadsKpis): void {
    this.kpis = { total: k.total, novos: k.novos, trial: k.emTrial, clientes: k.clientes, perdidos: k.perdidos };
  }

  private filtro(): Record<string, string | null> {
    return {
      q: this.searchTerm.trim() || null, status: this.statusFilter === 'ALL' ? null : this.statusFilter,
      canal: this.canalFilter === 'ALL' ? null : this.canalFilter, origem: this.sourceFilter === 'ALL' ? null : this.sourceFilter
    };
  }

  carregarLista(): void {
    this.isLoading = true;
    this.erro = null;
    this.http.listar(this.filtro()).subscribe({
      next: (l) => {
        this.dataSource.data = l;
        if (this.sourceFilter === 'ALL') { this.origens = Array.from(new Set(l.map((x) => x.origem))).sort(); }
        this.paginator?.firstPage();
        this.isLoading = false;
      },
      error: (e: Error) => { this.erro = e.message; this.isLoading = false; }
    });
  }

  statusView(status: string): { label: string; color: string; bg: string } {
    const s = STATUS_LEAD.find((x) => x.valor === status);
    return s ? { label: s.rotulo, color: s.color, bg: s.bg } : { label: status, color: '#616161', bg: '#f5f5f5' };
  }

  formatPhone(t: string | null): string {
    const d = (t || '').replace(/\D/g, '').replace(/^55(?=\d{10,11}$)/, '');
    if (d.length === 11) { return `(${d.slice(0, 2)}) ${d.slice(2, 7)}-${d.slice(7)}`; }
    if (d.length === 10) { return `(${d.slice(0, 2)}) ${d.slice(2, 6)}-${d.slice(6)}`; }
    return t || '—';
  }

  changeStatus(l: SaasLead, s: LeadStatus): void {
    if (s === l.status) { return; }
    if (s === 'LOST') {
      this.dialog.open(MotivoPerdaDialogComponent, { width: '440px', data: l.nome }).afterClosed().subscribe((m: string | undefined) => {
        if (m) { this.enviarStatus(l, s, m); }
      });
      return;
    }
    this.enviarStatus(l, s, null);
  }

  private enviarStatus(l: SaasLead, s: LeadStatus, motivo: string | null): void {
    this.http.status(l.id, s, motivo).subscribe({
      next: (n) => {
        this.dataSource.data = this.dataSource.data.map((x) => (x.id === n.id ? n : x));
        this.snackBar.open(`${l.nome}: ${this.statusView(s).label}`, 'Fechar', { duration: 2500 });
        this.http.kpis().subscribe((k) => this.aplicarKpis(k));
      },
      error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
    });
  }

  abrir(l: SaasLead | null): void {
    this.dialog.open(LeadDialogComponent, { width: '700px', maxWidth: '95vw', autoFocus: false, data: { lead: l, origens: this.origens } })
      .afterClosed().subscribe((r) => {
        if (r) { this.snackBar.open('Lead salvo', 'Fechar', { duration: 3000 }); this.load(); }
      });
  }

  exportar(tipo: 'csv' | 'xlsx'): void {
    this.http.relatorio(tipo, this.filtro()).subscribe({
      next: (b) => baixarBlob(b, `leads.${tipo}`),
      error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
    });
  }
}
