import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { debounceTime } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import { RegulamentacoesHttpService, mensagemErroRegulamentacao } from '../../../services/compliance/regulamentacoes-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import {
  COMPLIANCE_LABEL, CATEGORIA_LABEL, CRITICIDADE_LABEL, ComplianceMatriz, Criticidade, MatrizPaisProdutoLinha,
  MotorImpactoResultado, PERMITIDO_LABEL, Permitido, Regulamentacao, RegulamentacaoCategoria, RegulamentacaoFiltro,
  RegulamentacaoKpis, RegulamentacaoOpcoes, RegulamentacaoStatus, RegulamentacaoTipo, STATUS_LABEL, TIPO_LABEL,
} from '../../../../types/regulamentacoes';
import { RegulamentacaoDialogComponent } from './regulamentacao-dialog/regulamentacao-dialog.component';
import { RegulamentacaoDetailDialogComponent } from './regulamentacao-detail-dialog/regulamentacao-detail-dialog.component';

const LINKS: Record<string, string> = {
  exportacoesAfetadas: '/home-logged/exportacao/detalhes',
  embarquesAfetados: '/home-logged/embarques',
  licencasAfetadas: '/home-logged/compliance/licencas',
  certificadosAfetados: '/home-logged/documentos/certificados',
};

/**
 * Tela Regulamentações (Requisitos 1 a 5) sobre o BFF real: KPIs do Motor_Regulatorio, Matriz País × Produto,
 * filtros com combos de cadastro, lista paginada no servidor, Analisar Impacto e PDF gerado no servidor. Sem mocks.
 */
@Component({
  selector: 'app-regulamentacoes',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    ReactiveFormsModule, RouterLink, MatButtonModule, MatCardModule, MatDialogModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatPaginatorModule, MatProgressBarModule, MatSelectModule, MatSnackBarModule, MatTableModule,
    MatTooltipModule, RefAutocompleteComponent, HasPermissionDirective,
  ],
  templateUrl: './regulamentacoes.component.html',
  styleUrls: ['./regulamentacoes.component.scss'],
})
export class RegulamentacoesComponent implements OnInit {
  private readonly svc = inject(RegulamentacoesHttpService);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  readonly kpis = signal<RegulamentacaoKpis | null>(null);
  readonly itens = signal<Regulamentacao[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly matriz = signal<MatrizPaisProdutoLinha[]>([]);
  readonly matrizTotal = signal(0);
  readonly matrizPage = signal(0);
  readonly matrizSelecionada = signal<MatrizPaisProdutoLinha | null>(null);
  readonly impacto = signal<{ titulo: string; r: MotorImpactoResultado } | null>(null);
  readonly selecionada = signal<Regulamentacao | null>(null);
  readonly opcoes = signal<RegulamentacaoOpcoes>({ categorias: [], tipos: [], status: [], criticidades: [] });
  readonly paises = signal<RefOption[]>([]);
  readonly produtos = signal<RefOption[]>([]);
  readonly carregando = signal(false);
  readonly analisando = signal(false);
  readonly exportando = signal(false);
  readonly erro = signal<string | null>(null);

  readonly colunas = ['numero', 'titulo', 'pais', 'orgao', 'categoria', 'criticidade', 'status', 'vigencia', 'score', 'operacoes', 'acoes'];
  readonly colunasMatriz = ['produto', 'pais', 'permitido', 'certificados', 'licencas', 'risco', 'compliance'];
  readonly grupos: { key: keyof MotorImpactoResultado; label: string; icon: string }[] = [
    { key: 'exportacoesAfetadas', label: 'Exportações', icon: 'local_shipping' },
    { key: 'embarquesAfetados', label: 'Embarques', icon: 'directions_boat' },
    { key: 'licencasAfetadas', label: 'Licenças', icon: 'gavel' },
    { key: 'certificadosAfetados', label: 'Certificados', icon: 'verified' },
  ];

  readonly filtros = new FormGroup({
    q: new FormControl('', { nonNullable: true }),
    categoria: new FormControl<RegulamentacaoCategoria | ''>('', { nonNullable: true }),
    tipo: new FormControl<RegulamentacaoTipo | ''>('', { nonNullable: true }),
    status: new FormControl<RegulamentacaoStatus | ''>('', { nonNullable: true }),
    criticidade: new FormControl<Criticidade | ''>('', { nonNullable: true }),
    pais: new FormControl('', { nonNullable: true }),
    produtoId: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    this.svc.opcoes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (o) => this.opcoes.set(o), error: (e) => this.falha(e) });
    this.svc.paises().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => this.paises.set(l), error: () => undefined });
    this.svc.produtos().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => this.produtos.set(l), error: () => undefined });
    this.filtros.valueChanges.pipe(debounceTime(350), takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      this.page.set(0);
      this.matrizPage.set(0);
      this.carregarLista();
      this.carregarMatriz();
    });
    this.recarregar();
  }

  recarregar(): void {
    this.carregarKpis();
    this.carregarLista();
    this.carregarMatriz();
  }

  private filtro(): RegulamentacaoFiltro {
    return this.filtros.getRawValue();
  }

  carregarKpis(): void {
    this.svc.kpis().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (k) => this.kpis.set(k), error: (e) => this.falha(e) });
  }

  carregarLista(): void {
    this.carregando.set(true);
    this.svc.listar(this.filtro(), this.page(), this.size()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (p) => { this.itens.set(p.items); this.total.set(p.total); this.carregando.set(false); this.erro.set(null); },
      error: (e) => { this.carregando.set(false); this.falha(e); },
    });
  }

  carregarMatriz(): void {
    const f = this.filtros.getRawValue();
    this.svc.matriz(f.pais || undefined, f.produtoId || undefined, this.matrizPage(), 10)
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: (p) => { this.matriz.set(p.items); this.matrizTotal.set(p.total); },
        error: (e) => this.falha(e),
      });
  }

  paginar(e: PageEvent): void {
    this.page.set(e.pageIndex);
    this.size.set(e.pageSize);
    this.carregarLista();
  }

  paginarMatriz(e: PageEvent): void {
    this.matrizPage.set(e.pageIndex);
    this.carregarMatriz();
  }

  limpar(): void {
    this.filtros.reset();
    this.selecionada.set(null);
  }

  nova(): void {
    this.dialog.open(RegulamentacaoDialogComponent, { width: '920px', maxWidth: '96vw', maxHeight: '94vh', autoFocus: false })
      .afterClosed().subscribe((d) => {
        if (d) { this.snack.open('Regulamentação cadastrada.', 'OK', { duration: 3000 }); this.recarregar(); }
      });
  }

  abrir(r: Regulamentacao): void {
    this.selecionada.set(r);
    this.dialog.open(RegulamentacaoDetailDialogComponent, {
      width: '1040px', maxWidth: '96vw', maxHeight: '94vh', panelClass: 'regulamentacao-detail-panel', autoFocus: false,
      data: { id: r.id },
    }).afterClosed().subscribe((alterou) => { if (alterou) this.recarregar(); });
  }

  selecionar(r: Regulamentacao, ev?: Event): void {
    ev?.stopPropagation();
    this.selecionada.set(this.selecionada()?.id === r.id ? null : r);
  }

  /** Com uma regulamentação selecionada, impacto dela; senão, consolidado das ativas (Requisito 4.5). */
  analisarImpacto(): void {
    const sel = this.selecionada();
    this.analisando.set(true);
    this.svc.analisarImpacto(sel?.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => {
        this.analisando.set(false);
        this.impacto.set({ titulo: sel ? `${sel.numeroOficial} — ${sel.titulo}` : 'Consolidado das regulamentações ativas', r });
      },
      error: (e) => { this.analisando.set(false); this.falha(e); },
    });
  }

  exportarPdf(): void {
    this.exportando.set(true);
    this.svc.relatorioPdf(this.filtro()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (b) => {
        this.exportando.set(false);
        const url = URL.createObjectURL(b);
        const a = document.createElement('a');
        a.href = url;
        a.download = 'regulamentacoes.pdf';
        a.click();
        setTimeout(() => URL.revokeObjectURL(url), 1000);
      },
      error: (e) => { this.exportando.set(false); this.falha(e); },
    });
  }

  link(grupo: keyof MotorImpactoResultado, id: string): string[] {
    const base = LINKS[grupo as string];
    return grupo === 'exportacoesAfetadas' ? [base, id] : [base];
  }

  afetados(r: MotorImpactoResultado, key: keyof MotorImpactoResultado): { id: string; rotulo: string }[] {
    return (r[key] as { id: string; rotulo: string }[]) ?? [];
  }

  private falha(e: unknown): void {
    this.erro.set(mensagemErroRegulamentacao(e));
  }

  // --- rótulos ---
  categoria(c: RegulamentacaoCategoria): string { return CATEGORIA_LABEL[c] ?? c; }
  tipo(t: RegulamentacaoTipo): string { return TIPO_LABEL[t] ?? t; }
  status(s: RegulamentacaoStatus): string { return STATUS_LABEL[s] ?? s; }
  criticidade(c: Criticidade | null): string { return c ? CRITICIDADE_LABEL[c] ?? c : 'Sem dados'; }
  permitido(p: Permitido | null): string { return p ? PERMITIDO_LABEL[p] : 'Sem dados'; }
  compliance(c: ComplianceMatriz | null): string { return c ? COMPLIANCE_LABEL[c] : 'Sem dados'; }
  classeCriticidade(c: Criticidade | null): string {
    return ({ BAIXA: 'crit-low', MEDIA: 'crit-medium', ALTA: 'crit-high', CRITICA: 'crit-critical' } as Record<string, string>)[c ?? ''] ?? '';
  }
  classeStatus(s: RegulamentacaoStatus): string {
    return ({ RASCUNHO: 'status-draft', EM_REVISAO: 'status-review', ATIVA: 'status-active', SUSPENSA: 'status-suspended',
      REVOGADA: 'status-revoked', EXPIRADA: 'status-expired', SUBSTITUIDA: 'status-replaced', ARQUIVADA: 'status-archived' } as Record<string, string>)[s] ?? '';
  }
  classePermitido(p: Permitido | null): string { return p ? `allowed-${p.toLowerCase()}` : 'sem-dados'; }
  classeCompliance(c: ComplianceMatriz | null): string { return c ? `compliance-${c.toLowerCase().replace('_', '-')}` : 'sem-dados'; }
  classeScore(s: number): string { return s >= 80 ? 'score-critical' : s >= 60 ? 'score-high' : s >= 40 ? 'score-medium' : 'score-low'; }
  data(iso?: string | null): string { return iso ? iso.split('-').reverse().join('/') : '—'; }
}
