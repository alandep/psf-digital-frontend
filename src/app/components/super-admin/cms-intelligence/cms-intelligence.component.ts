import { AfterViewInit, Component, OnInit, ViewChild, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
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
import { IMPACT_STYLES, ImpactLevel } from '../../../../types/intelligence';
import { CmsContagens, CmsCuradoriaHttpService, CmsItem } from '../../../services/super-admin/cms-curadoria-http.service';
import { AgendarDialogComponent } from './agendar-dialog.component';
import { AuthProfileService } from '../../../../services/authProfileService';

interface ChipView { label: string; color: string; bg: string; }

const TIPOS: Record<string, string> = {
  FX: 'Câmbio', ALERT: 'Alerta', NEWS: 'Notícia', OPPORTUNITY: 'Oportunidade', REGULATION: 'Regulação'
};

/** Curadoria do CMS Intelligence sobre o backend real (aprovação, publicação, agendamento e análise Gemini). Sem mock. */
@Component({
  selector: 'app-cms-intelligence',
  standalone: true,
  imports: [
    CommonModule, FormsModule, MatCardModule, MatButtonModule, MatIconModule, MatTableModule, MatPaginatorModule, MatSortModule,
    MatFormFieldModule, MatInputModule, MatSelectModule, MatMenuModule, MatTooltipModule, MatSnackBarModule, MatProgressBarModule,
    MatDialogModule,
  ],
  templateUrl: './cms-intelligence.component.html',
  styleUrls: ['./cms-intelligence.component.scss'],
})
export class CmsIntelligenceComponent implements OnInit, AfterViewInit {
  private http = inject(CmsCuradoriaHttpService);
  private auth = inject(AuthProfileService);
  private snackBar = inject(MatSnackBar);
  private dialog = inject(MatDialog);

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  stats: { collected: number; grouped: number; analyzed: number; published: number; pendingReview: number; scheduled: number } | null = null;
  isLoading = false;
  erro: string | null = null;
  analisando = new Set<string>();
  displayedColumns = ['title', 'type', 'source', 'impactLevel', 'reviewStatus', 'publicationStatus', 'updatedAt', 'actions'];
  dataSource = new MatTableDataSource<CmsItem>([]);
  expandedId: string | null = null;
  searchTerm = '';
  reviewFilter = 'ALL';
  reviewOptions = [
    { value: 'ALL', label: 'Todos' }, { value: 'DRAFT', label: 'Rascunho' }, { value: 'REVIEW_REQUIRED', label: 'Aguardando revisão' },
    { value: 'APPROVED', label: 'Aprovado' }, { value: 'REJECTED', label: 'Rejeitado' },
  ];

  get podeEditar(): boolean { return this.auth.can('super-admin/cms-intelligence', 'edit'); }

  ngOnInit(): void { this.load(); }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
    this.dataSource.sortingDataAccessor = (i, col) => col === 'updatedAt' ? (i.updatedAt ?? '') : String((i as unknown as Record<string, unknown>)[col] ?? '');
    this.dataSource.filterPredicate = (i: CmsItem, filter: string) => {
      const f = JSON.parse(filter) as { term: string; review: string };
      const term = f.term.trim().toLowerCase();
      const alvo = `${i.title} ${i.sourceName ?? ''} ${this.tipo(i.type)} ${i.country ?? ''} ${i.sector ?? ''}`.toLowerCase();
      return (!term || alvo.includes(term)) && (f.review === 'ALL' || i.reviewStatus === f.review);
    };
    this.applyFilter();
  }

  load(): void {
    this.isLoading = true;
    this.erro = null;
    this.http.painel().subscribe({
      next: (p) => { this.aplicar(p.contagens, p.itens); this.isLoading = false; },
      error: (e: Error) => { this.erro = e.message; this.isLoading = false; }
    });
  }

  private aplicar(c: CmsContagens, itens: CmsItem[]): void {
    this.stats = { collected: c.coletados, grouped: c.agrupados, analyzed: c.analisados, published: c.publicados,
      pendingReview: c.aguardandoRevisao, scheduled: c.agendados };
    this.dataSource.data = itens;
    this.applyFilter();
  }

  applyFilter(): void {
    this.dataSource.filter = JSON.stringify({ term: this.searchTerm, review: this.reviewFilter });
    if (this.dataSource.paginator) { this.dataSource.paginator.firstPage(); }
  }

  trackById(_: number, row: CmsItem): string { return row.id; }
  toggleExpand(row: CmsItem): void { this.expandedId = this.expandedId === row.id ? null : row.id; }
  tipo(t: string): string { return TIPOS[t] ?? t; }

  impactView(level: string | null): ChipView {
    const s = level ? IMPACT_STYLES[level as ImpactLevel] : undefined;
    return s ? { label: s.label, color: s.color, bg: s.bg } : { label: 'Não avaliado', color: '#616161', bg: '#f5f5f5' };
  }

  reviewView(status: string): ChipView {
    switch (status) {
      case 'APPROVED': return { label: 'Aprovado', color: '#2e7d32', bg: '#e8f5e9' };
      case 'REVIEW_REQUIRED': return { label: 'Aguardando revisão', color: '#ef6c00', bg: '#fff3e0' };
      case 'REJECTED': return { label: 'Rejeitado', color: '#c62828', bg: '#ffebee' };
      case 'DRAFT': return { label: 'Rascunho', color: '#616161', bg: '#f5f5f5' };
      default: return { label: status, color: '#616161', bg: '#f5f5f5' };
    }
  }

  /** SCHEDULED sem data é o estado "ainda não publicado". */
  publicationView(i: CmsItem): ChipView {
    switch (i.publicationStatus) {
      case 'PUBLISHED': return { label: 'Publicado', color: '#2e7d32', bg: '#e8f5e9' };
      case 'SCHEDULED': return i.scheduledAt
        ? { label: 'Agendado ' + new Date(i.scheduledAt).toLocaleString('pt-BR', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' }),
            color: '#1565c0', bg: '#e3f2fd' }
        : { label: '—', color: '#90a4ae', bg: '#f5f5f5' };
      case 'EXPIRED': return { label: 'Expirado', color: '#ef6c00', bg: '#fff3e0' };
      case 'ARCHIVED': return { label: 'Arquivado', color: '#616161', bg: '#f5f5f5' };
      default: return { label: '—', color: '#90a4ae', bg: '#f5f5f5' };
    }
  }

  podeAprovar(i: CmsItem): boolean { return i.reviewStatus !== 'APPROVED' && i.reviewStatus !== 'REJECTED'; }
  podeRejeitar(i: CmsItem): boolean { return i.reviewStatus !== 'REJECTED'; }
  podePublicar(i: CmsItem): boolean { return i.reviewStatus === 'APPROVED' && i.publicationStatus !== 'PUBLISHED'; }
  podeArquivar(i: CmsItem): boolean { return i.publicationStatus !== 'ARCHIVED'; }

  private executar(obs: Observable<unknown>, msg: string): void {
    this.isLoading = true;
    obs.subscribe({
      next: () => { this.snackBar.open(msg, 'Fechar', { duration: 3000 }); this.load(); },
      error: (e: Error) => { this.isLoading = false; this.snackBar.open(e.message, 'Fechar', { duration: 5000 }); }
    });
  }

  aprovar(row: CmsItem): void { this.executar(this.http.aprovar(row.id), `"${row.title}" aprovado`); }
  rejeitar(row: CmsItem): void { this.executar(this.http.rejeitar(row.id), `"${row.title}" rejeitado e retirado da vitrine`); }
  publicar(row: CmsItem): void { this.executar(this.http.publicar(row.id), `"${row.title}" publicado`); }
  arquivar(row: CmsItem): void { this.executar(this.http.arquivar(row.id), `"${row.title}" arquivado`); }

  agendar(row: CmsItem): void {
    if (row.reviewStatus !== 'APPROVED') {
      this.snackBar.open('Aprove o conteúdo antes de agendar a publicação.', 'Fechar', { duration: 4000 });
      return;
    }
    this.dialog.open(AgendarDialogComponent, { width: '460px', data: { id: row.id, titulo: row.title } }).afterClosed()
      .subscribe((d: Date | undefined) => {
        if (d) {
          this.snackBar.open(`Publicação agendada para ${d.toLocaleString('pt-BR')}`, 'Fechar', { duration: 3500 });
          this.load();
        }
      });
  }

  analisarIa(row: CmsItem): void {
    this.analisando.add(row.id);
    this.http.analisarIa(row.id).subscribe({
      next: (r) => {
        this.analisando.delete(row.id);
        this.dataSource.data = this.dataSource.data.map((x) => (x.id === r.item.id ? r.item : x));
        this.snackBar.open(r.aviso, 'Fechar', { duration: 4000 });
        if (r.origem === 'IA' && this.stats && !row.aiAnalysis) { this.stats = { ...this.stats, analyzed: this.stats.analyzed + 1 }; }
      },
      error: (e: Error) => { this.analisando.delete(row.id); this.snackBar.open(e.message, 'Fechar', { duration: 5000 }); }
    });
  }
}
