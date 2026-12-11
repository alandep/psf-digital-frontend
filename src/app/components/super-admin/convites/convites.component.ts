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
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { AuthProfileService } from '../../../../services/authProfileService';
import { nomePais } from '../../../shared/data/paises';
import {
  Convite, ConvitesHttpService, KpisConvites, OpcoesConvite, STATUS_CONVITE
} from '../../../services/super-admin/convites-http.service';
import { ConviteDialogComponent } from './convite-dialog.component';
import { ConviteDetalheDialogComponent } from './convite-detalhe-dialog.component';

/** Convites de Experimentação (Super Admin) sobre /bff/super-admin/convites. Sem mock. */
@Component({
  selector: 'app-convites',
  standalone: true,
  imports: [CommonModule, FormsModule, MatCardModule, MatButtonModule, MatIconModule, MatTableModule, MatPaginatorModule, MatSortModule,
    MatFormFieldModule, MatInputModule, MatSelectModule, MatTooltipModule, MatSnackBarModule, MatProgressBarModule, MatDialogModule],
  templateUrl: './convites.component.html',
  styleUrls: ['../leads/leads.component.scss', './convites.component.scss'],
})
export class ConvitesComponent implements OnInit, AfterViewInit {
  private http = inject(ConvitesHttpService);
  private auth = inject(AuthProfileService);
  private snackBar = inject(MatSnackBar);
  private dialog = inject(MatDialog);
  private destroyRef = inject(DestroyRef);
  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  isLoading = false;
  erro: string | null = null;
  kpis: KpisConvites | null = null;
  opcoes: OpcoesConvite | null = null;
  displayedColumns = ['nome', 'empresa', 'email', 'periodo', 'status', 'enviadoEm', 'trialFim', 'actions'];
  dataSource = new MatTableDataSource<Convite>([]);
  searchTerm = '';
  statusFilter = 'ALL';
  readonly statusOptions = STATUS_CONVITE;
  readonly buscar$ = new Subject<string>();
  readonly pais = nomePais;

  get podeCriar(): boolean { return this.auth.can('super-admin/convites', 'create'); }

  ngOnInit(): void {
    this.buscar$.pipe(debounceTime(350), distinctUntilChanged(), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregarLista());
    this.http.opcoes().subscribe({ next: (o) => (this.opcoes = o), error: (e: Error) => (this.erro = e.message) });
    this.load();
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
    this.dataSource.sortingDataAccessor = (c, col) => {
      switch (col) {
        case 'nome': return c.nome.toLowerCase();
        case 'empresa': return c.empresa.toLowerCase();
        case 'enviadoEm': return c.enviadoEm ?? '';
        case 'trialFim': return c.trialFim ?? '';
        default: return '';
      }
    };
  }

  load(): void {
    this.http.kpis().subscribe({ next: (k) => (this.kpis = k), error: (e: Error) => (this.erro = e.message) });
    this.carregarLista();
  }

  carregarLista(): void {
    this.isLoading = true;
    this.erro = null;
    this.http.listar(this.searchTerm.trim() || null, this.statusFilter === 'ALL' ? null : this.statusFilter).subscribe({
      next: (l) => { this.dataSource.data = l; this.paginator?.firstPage(); this.isLoading = false; },
      error: (e: Error) => { this.erro = e.message; this.isLoading = false; }
    });
  }

  statusView(status: string): { label: string; color: string; bg: string } {
    const s = STATUS_CONVITE.find((x) => x.valor === status);
    return s ? { label: s.rotulo, color: s.color, bg: s.bg } : { label: status, color: '#616161', bg: '#f5f5f5' };
  }

  editavel(c: Convite): boolean { return c.status === 'RASCUNHO' || c.status === 'PENDENTE' || c.status === 'EXPIRADO'; }

  novo(): void { this.abrirForm(null); }

  editar(c: Convite, ev?: Event): void { ev?.stopPropagation(); this.abrirForm(c); }

  private abrirForm(c: Convite | null): void {
    if (!this.opcoes) { return; }
    this.dialog.open(ConviteDialogComponent, { width: '780px', maxWidth: '95vw', autoFocus: false, data: { convite: c, opcoes: this.opcoes } })
      .afterClosed().subscribe((r: { convite: Convite; enviado: boolean } | undefined) => {
        if (!r) { return; }
        this.snackBar.open(r.enviado ? `Convite enviado para ${r.convite.email}` : 'Convite salvo sem enviar', 'Fechar', { duration: 3500 });
        this.load();
      });
  }

  detalhe(c: Convite): void {
    if (!this.opcoes) { return; }
    this.dialog.open(ConviteDetalheDialogComponent, { width: '820px', maxWidth: '95vw', autoFocus: false, data: { id: c.id, opcoes: this.opcoes } })
      .afterClosed().subscribe((alterado) => { if (alterado) { this.load(); } });
  }
}
