import { AfterViewInit, Component, OnInit, ViewChild, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatChipsModule } from '@angular/material/chips';
import { MatTableModule, MatTableDataSource } from '@angular/material/table';
import { MatPaginator, MatPaginatorModule } from '@angular/material/paginator';
import { MatSort, MatSortModule } from '@angular/material/sort';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { SaasAdminHttpService, SaasPainel } from '../../../services/super-admin/saas-admin-http.service';
import { SaasAcao, SaasAcoesDialogComponent } from './saas-acoes-dialog.component';
import { AuthProfileService } from '../../../../services/authProfileService';

interface ChipView { label: string; color: string; bg: string; }
interface AlertItem { icon: string; color: string; text: string; }
interface MrrBar { plan: string; mrr: number; percent: number; empresas: number; }
interface FunnelBar { key: string; label: string; count: number; percent: number; conversion: number | null; }
interface Kpis { mrr: number; arr: number; arpa: number; activeCompanies: number; trials: number; pastDue: number; churnRate: number; }
interface NorthStar { value: number; trendPercent: number | null; label: string; description: string; }
interface Financial {
  mrr: number; arr: number; arpa: number; grossRevenue: number; paymentFees: number; taxes: number; aiOcrCloud: number;
  contributionMargin: number; fixedCosts: number; operatingContribution: number; customers: number; breakEvenCustomers: number | string;
}
interface EconomicsRow {
  tenantId: string; company: string; subscription: number; aiCost: number; ocrCost: number; storageCost: number; cloudCost: number;
  contribution: number; marginPercent: number | null; score: string;
}
interface TenantRow {
  id: string; company: string; cnpj: string; planName: string; planCode: string | null; status: string; mrr: number;
  nextBilling: string | null; usersCount: number;
}

const NIVEL_COR: Record<string, string> = { ERRO: '#c62828', ATENCAO: '#ef6c00', INFO: '#1565c0' };

/** EIP Business Command Center sobre /bff/super-admin/saas (dados cross-tenant reais + análise Gemini). Sem mock. */
@Component({
  selector: 'app-saas-command-center',
  standalone: true,
  imports: [
    CommonModule, FormsModule, MatCardModule, MatButtonModule, MatIconModule, MatChipsModule, MatTableModule, MatPaginatorModule,
    MatSortModule, MatFormFieldModule, MatInputModule, MatSelectModule, MatMenuModule, MatTooltipModule, MatSnackBarModule,
    MatDialogModule, MatProgressBarModule,
  ],
  templateUrl: './saas-command-center.component.html',
  styleUrls: ['./saas-command-center.component.scss'],
})
export class SaasCommandCenterComponent implements OnInit, AfterViewInit {
  private http = inject(SaasAdminHttpService);
  private auth = inject(AuthProfileService);
  private snackBar = inject(MatSnackBar);
  private dialog = inject(MatDialog);

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  metrics: Kpis | null = null;
  mrrBars: MrrBar[] = [];
  alerts: AlertItem[] = [];
  analise: SaasPainel['analise'] | null = null;
  isLoading = false;
  erro: string | null = null;
  geradoEm: string | null = null;
  cotacao: string | null = null;
  financial: Financial | null = null;
  unitEconomics: EconomicsRow[] = [];
  funnelBars: FunnelBar[] = [];
  northStar: NorthStar | null = null;

  economicsColumns = ['company', 'subscription', 'aiCost', 'ocrCost', 'storageCost', 'cloudCost', 'contribution', 'marginPercent', 'score'];
  displayedColumns = ['company', 'cnpj', 'planName', 'status', 'mrr', 'nextBilling', 'usersCount', 'actions'];
  dataSource = new MatTableDataSource<TenantRow>([]);
  searchTerm = '';
  statusFilter = 'ALL';
  statusOptions = [
    { value: 'ALL', label: 'Todos os status' }, { value: 'ACTIVE', label: 'Ativo' }, { value: 'TRIALING', label: 'Em avaliação' },
    { value: 'PAST_DUE', label: 'Pagamento pendente' }, { value: 'GRACE_PERIOD', label: 'Período de carência' },
    { value: 'SUSPENDED', label: 'Suspenso' }, { value: 'CANCELED', label: 'Cancelado' }, { value: 'SEM_ASSINATURA', label: 'Sem assinatura' },
  ];

  get podeEditar(): boolean { return this.auth.can('super-admin/saas', 'edit'); }

  ngOnInit(): void { this.load(); }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
    this.dataSource.filterPredicate = (t: TenantRow, filter: string) => {
      const f = JSON.parse(filter) as { term: string; status: string };
      const term = f.term.trim().toLowerCase();
      const digits = term.replace(/\D/g, '');
      const matchTerm = !term || t.company.toLowerCase().includes(term) || (!!digits && t.cnpj.replace(/\D/g, '').includes(digits));
      return matchTerm && (f.status === 'ALL' || t.status === f.status);
    };
    this.applyFilter();
  }

  load(atualizar = false): void {
    this.isLoading = true;
    this.erro = null;
    this.http.painel(atualizar).subscribe({
      next: (p) => { this.aplicar(p); this.isLoading = false; },
      error: (e: Error) => { this.erro = e.message; this.isLoading = false; }
    });
  }

  private aplicar(p: SaasPainel): void {
    const k = p.kpis;
    this.metrics = { mrr: k.mrr, arr: k.arr, arpa: k.arpa, activeCompanies: k.empresasAtivas, trials: k.trials, pastDue: k.inadimplentes,
      churnRate: k.churnPct };
    const max = Math.max(...p.mrrPorPlano.map((x) => x.mrr), 1);
    this.mrrBars = p.mrrPorPlano.map((x) => ({ plan: x.plano, mrr: x.mrr, empresas: x.empresas, percent: Math.round((x.mrr / max) * 100) }));
    this.alerts = p.alertas.map((a) => ({ icon: a.icone, color: NIVEL_COR[a.nivel] ?? '#616161', text: a.texto }));
    this.analise = p.analise;
    this.geradoEm = p.geradoEm;
    const s = p.saude;
    this.cotacao = s.cotacaoUsd ? `USD ${s.cotacaoUsd.toLocaleString('pt-BR', { minimumFractionDigits: 4 })} (${s.cotacaoFonte}`
      + `${s.cotacaoData ? ', ' + s.cotacaoData.split('-').reverse().join('/') : ''})` : null;
    this.financial = { mrr: s.mrr, arr: s.arr, arpa: s.arpa, grossRevenue: s.receitaBruta, paymentFees: s.taxasPagamento,
      taxes: s.impostos, aiOcrCloud: s.iaOcrCloud, contributionMargin: s.margemContribuicao, fixedCosts: s.custosFixos,
      operatingContribution: s.contribuicaoOperacional, customers: s.clientes, breakEvenCustomers: s.breakEven ?? '—' };
    this.unitEconomics = p.unitEconomics.map((u) => ({ tenantId: u.orgId, company: u.empresa, subscription: u.assinatura, aiCost: u.ia,
      ocrCost: u.ocr, storageCost: u.storage, cloudCost: u.cloud, contribution: u.contribuicao, marginPercent: u.margemPct, score: u.score }));
    const base = p.funil.length ? p.funil[0].valor || 1 : 1;
    this.funnelBars = p.funil.map((f) => ({ key: f.chave, label: f.rotulo, count: f.valor, conversion: f.conversaoPct,
      percent: Math.min(100, Math.round((f.valor / Math.max(base, ...p.funil.map((x) => x.valor), 1)) * 100)) }));
    this.northStar = { value: p.northStar.valor, trendPercent: p.northStar.variacaoPct, label: 'Empresas com exportações ativas no EIP',
      description: `Empresas que criaram ao menos uma exportação nos últimos 30 dias (30 dias anteriores: ${p.northStar.anterior}).` };
    this.dataSource.data = p.empresas.map((e) => ({ id: e.orgId, company: e.empresa, cnpj: this.formatCnpj(e.cnpj), planName: e.plano ?? '—',
      planCode: e.planCode, status: e.status, mrr: e.mrr, nextBilling: e.proximaCobranca, usersCount: e.usuarios }));
    this.applyFilter();
  }

  trackByTenantId(_: number, row: EconomicsRow): string { return row.tenantId; }
  trackByStage(_: number, s: FunnelBar): string { return s.key; }
  formatNumber(n: number): string { return new Intl.NumberFormat('pt-BR').format(n || 0); }
  formatCurrency(value: number): string {
    return new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' }).format(value || 0);
  }
  private formatCnpj(c: string | null): string {
    const d = (c || '').replace(/\D/g, '');
    return d.length === 14 ? d.replace(/^(\d{2})(\d{3})(\d{3})(\d{4})(\d{2})$/, '$1.$2.$3/$4-$5') : (c || '—');
  }

  applyFilter(): void {
    this.dataSource.filter = JSON.stringify({ term: this.searchTerm, status: this.statusFilter });
    if (this.dataSource.paginator) { this.dataSource.paginator.firstPage(); }
  }

  statusView(status: string): ChipView {
    switch (status) {
      case 'ACTIVE': return { label: 'Ativo', color: '#2e7d32', bg: '#e8f5e9' };
      case 'PAST_DUE': return { label: 'Pagamento pendente', color: '#ef6c00', bg: '#fff3e0' };
      case 'GRACE_PERIOD': return { label: 'Período de carência', color: '#ef6c00', bg: '#fff3e0' };
      case 'SUSPENDED': return { label: 'Suspenso', color: '#c62828', bg: '#ffebee' };
      case 'TRIALING': return { label: 'Em avaliação', color: '#1565c0', bg: '#e3f2fd' };
      case 'CANCELED': return { label: 'Cancelado', color: '#616161', bg: '#f5f5f5' };
      case 'TERMINATED': return { label: 'Encerrado', color: '#616161', bg: '#f5f5f5' };
      case 'SEM_ASSINATURA': return { label: 'Sem assinatura', color: '#616161', bg: '#f5f5f5' };
      default: return { label: status, color: '#616161', bg: '#f5f5f5' };
    }
  }

  scoreView(score: string): ChipView {
    switch (score) {
      case 'GREEN': return { label: 'Saudável', color: '#2e7d32', bg: '#e8f5e9' };
      case 'YELLOW': return { label: 'Atenção', color: '#ef6c00', bg: '#fff3e0' };
      case 'RED': return { label: 'Crítico', color: '#c62828', bg: '#ffebee' };
      case 'SEM_RECEITA': return { label: 'Sem receita', color: '#616161', bg: '#f5f5f5' };
      default: return { label: score, color: '#616161', bg: '#f5f5f5' };
    }
  }

  isSuspended(t: TenantRow): boolean { return t.status === 'SUSPENDED'; }
  temAssinatura(t: TenantRow): boolean { return t.status !== 'SEM_ASSINATURA'; }

  verAssinatura(t: TenantRow): void { this.abrir('assinatura', t); }
  alterarPlano(t: TenantRow): void { this.abrir('plano', t, 'Plano alterado'); }
  parametros(): void { this.abrir('parametros', null, 'Parâmetros salvos'); }

  toggleSuspensao(t: TenantRow): void {
    if (!this.isSuspended(t)) { this.abrir('suspender', t, `${t.company} suspensa`); return; }
    this.http.reativar(t.id).subscribe({
      next: () => { this.snackBar.open(`${t.company} reativada`, 'Fechar', { duration: 3000 }); this.load(true); },
      error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
    });
  }

  private abrir(acao: SaasAcao, t: TenantRow | null, sucesso?: string): void {
    this.dialog.open(SaasAcoesDialogComponent, {
      width: acao === 'assinatura' ? '720px' : '560px', maxWidth: '95vw', autoFocus: false,
      data: { acao, orgId: t?.id, empresa: t?.company, planCode: t?.planCode }
    }).afterClosed().subscribe((ok) => {
      if (ok && sucesso) {
        this.snackBar.open(sucesso, 'Fechar', { duration: 3000 });
        this.load(true);
      }
    });
  }
}
