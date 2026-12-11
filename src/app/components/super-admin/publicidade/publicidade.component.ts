import { AfterViewInit, Component, OnInit, ViewChild, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule, MatTableDataSource } from '@angular/material/table';
import { MatPaginator, MatPaginatorModule } from '@angular/material/paginator';
import { MatSort, MatSortModule } from '@angular/material/sort';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { Anunciante, CampanhaView, PublicidadeHttpService, PublicidadePainel } from '../../../services/super-admin/publicidade-http.service';
import { AnuncianteDialogComponent } from './anunciante-dialog.component';
import { CampanhaDialogComponent } from './campanha-dialog.component';
import { AuthProfileService } from '../../../../services/authProfileService';

interface ChipView { label: string; color: string; bg: string; }
interface Linha {
  id: string; advertiser: string; name: string; placement: string; startAt: string | null; endAt: string | null; status: string;
  impressions: number; clicks: number; ctr: number; revenue: number; modelo: string; view: CampanhaView;
}

/** Publicidade & Monetização sobre /bff/cms/publicidade/gestao (anunciantes, campanhas, entrega real). Sem mock. */
@Component({
  selector: 'app-publicidade',
  standalone: true,
  imports: [CommonModule, MatCardModule, MatButtonModule, MatIconModule, MatTableModule, MatPaginatorModule, MatSortModule, MatMenuModule,
    MatTooltipModule, MatSnackBarModule, MatProgressBarModule, MatDialogModule],
  templateUrl: './publicidade.component.html',
  styleUrls: ['./publicidade.component.scss'],
})
export class PublicidadeComponent implements OnInit, AfterViewInit {
  private http = inject(PublicidadeHttpService);
  private auth = inject(AuthProfileService);
  private snackBar = inject(MatSnackBar);
  private dialog = inject(MatDialog);
  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  isLoading = false;
  erro: string | null = null;
  kpis: { activeCampaigns: number; totalImpressions: number; totalClicks: number; totalRevenue: number; avgCtr: number } | null = null;
  advertisers: Anunciante[] = [];
  displayedColumns = ['advertiser', 'name', 'placement', 'period', 'status', 'impressions', 'clicks', 'ctr', 'revenue', 'actions'];
  dataSource = new MatTableDataSource<Linha>([]);

  get podeCriar(): boolean { return this.auth.can('super-admin/publicidade', 'create'); }
  get podeEditar(): boolean { return this.auth.can('super-admin/publicidade', 'edit'); }

  ngOnInit(): void { this.load(); }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
  }

  load(): void {
    this.isLoading = true;
    this.erro = null;
    this.http.painel().subscribe({
      next: (p) => { this.aplicar(p); this.isLoading = false; },
      error: (e: Error) => { this.erro = e.message; this.isLoading = false; }
    });
  }

  private aplicar(p: PublicidadePainel): void {
    const m = p.metricas;
    this.kpis = { activeCampaigns: m.campanhasAtivas, totalImpressions: m.impressoes, totalClicks: m.cliques, totalRevenue: m.receita,
      avgCtr: m.ctrMedio };
    this.advertisers = p.anunciantes;
    this.dataSource.data = p.campanhas.map((v) => ({
      id: v.c.id, advertiser: v.c.anunciante ?? '—', name: v.c.nome, placement: v.posicionamentoRotulo, startAt: v.c.inicio, endAt: v.c.fim,
      status: v.c.status, impressions: v.c.impressoes, clicks: v.c.cliques, ctr: v.ctr, revenue: v.receita, modelo: v.c.modelo, view: v
    }));
  }

  trackByAdvertiserId(_: number, a: Anunciante): string { return a.id; }
  formatNumber(n: number): string { return new Intl.NumberFormat('pt-BR').format(n || 0); }
  formatCurrency(v: number): string { return new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' }).format(v || 0); }
  formatCnpj(c: string | null): string {
    const d = (c || '').replace(/\D/g, '');
    return d.length === 14 ? d.replace(/^(\d{2})(\d{3})(\d{3})(\d{4})(\d{2})$/, '$1.$2.$3/$4-$5') : (c || '');
  }

  statusView(status: string): ChipView {
    switch (status) {
      case 'ACTIVE': return { label: 'Ativa', color: '#2e7d32', bg: '#e8f5e9' };
      case 'PAUSED': return { label: 'Pausada', color: '#ef6c00', bg: '#fff3e0' };
      case 'ENDED': return { label: 'Encerrada', color: '#616161', bg: '#f5f5f5' };
      case 'PENDING_APPROVAL': return { label: 'Aguardando aprovação', color: '#1565c0', bg: '#e3f2fd' };
      case 'DRAFT': return { label: 'Rascunho', color: '#616161', bg: '#f5f5f5' };
      default: return { label: status, color: '#616161', bg: '#f5f5f5' };
    }
  }

  advertiserStatusView(status: string): ChipView {
    return status === 'ACTIVE' ? { label: 'Ativo', color: '#2e7d32', bg: '#e8f5e9' } : { label: 'Inativo', color: '#616161', bg: '#f5f5f5' };
  }

  novoAnunciante(): void { this.abrirAnunciante(null); }

  abrirAnunciante(a: Anunciante | null): void {
    if (a && !this.podeEditar) { return; }
    this.dialog.open(AnuncianteDialogComponent, { width: '680px', maxWidth: '95vw', autoFocus: false, data: a }).afterClosed()
      .subscribe((r) => { if (r) { this.snackBar.open('Anunciante salvo', 'Fechar', { duration: 3000 }); this.load(); } });
  }

  alternarAnunciante(a: Anunciante, ev: Event): void {
    ev.stopPropagation();
    const ativo = a.status !== 'ACTIVE';
    this.http.statusAnunciante(a.id, ativo).subscribe({
      next: () => {
        this.snackBar.open(ativo ? `${a.nomeFantasia} ativado` : `${a.nomeFantasia} inativado; campanhas em veiculação foram pausadas`,
          'Fechar', { duration: 4000 });
        this.load();
      },
      error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
    });
  }

  novaCampanha(): void {
    if (!this.advertisers.some((a) => a.status === 'ACTIVE')) {
      this.snackBar.open('Cadastre ou ative um anunciante antes de criar campanhas.', 'Fechar', { duration: 4000 });
      return;
    }
    this.abrirCampanha(null);
  }

  editar(c: Linha): void { this.abrirCampanha(c); }

  private abrirCampanha(l: Linha | null): void {
    this.dialog.open(CampanhaDialogComponent, {
      width: '820px', maxWidth: '96vw', autoFocus: false, data: { campanha: l?.view.c ?? null, anunciantes: this.advertisers }
    }).afterClosed().subscribe((r) => { if (r) { this.snackBar.open('Campanha salva', 'Fechar', { duration: 3000 }); this.load(); } });
  }

  pode(c: Linha, acao: string): boolean {
    switch (acao) {
      case 'editar': return c.status !== 'ENDED';
      case 'enviar': return c.status === 'DRAFT';
      case 'ativar': return ['DRAFT', 'PENDING_APPROVAL', 'PAUSED'].includes(c.status);
      case 'pausar': return c.status === 'ACTIVE';
      case 'encerrar': return c.status !== 'ENDED';
      default: return false;
    }
  }

  private executar(c: Linha, acao: 'enviar' | 'ativar' | 'pausar' | 'encerrar', msg: string): void {
    this.isLoading = true;
    this.http.acao(c.id, acao).subscribe({
      next: () => { this.snackBar.open(`"${c.name}" ${msg}`, 'Fechar', { duration: 3000 }); this.load(); },
      error: (e: Error) => { this.isLoading = false; this.snackBar.open(e.message, 'Fechar', { duration: 5000 }); }
    });
  }

  enviar(c: Linha): void { this.executar(c, 'enviar', 'enviada para aprovação'); }
  ativar(c: Linha): void { this.executar(c, 'ativar', 'ativada'); }
  pausar(c: Linha): void { this.executar(c, 'pausar', 'pausada'); }
  encerrar(c: Linha): void { this.executar(c, 'encerrar', 'encerrada'); }
}
