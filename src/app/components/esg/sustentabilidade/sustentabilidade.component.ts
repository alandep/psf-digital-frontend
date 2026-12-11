import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, OnInit, ViewChild, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { debounceTime, finalize } from 'rxjs';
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
  CertificacaoEsg, EsgHttpService, FATIA_LABEL, FONTE_MASSA_LABEL, OperacaoEsg, PainelEsg, RASTREIO_LABEL, Rastreabilidade,
  TIPO_CERT_LABEL, TipoCertificacaoEsg,
} from '../../../services/esg/esg-http.service';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { RegistrarCertificacaoDialogComponent } from '../dialogs/registrar-certificacao-dialog.component';

const COR_FATIA: Record<string, string> = { PRODUCAO: 'production', TRANSPORTE: 'transport' };

/** ESG & Sustentabilidade integrado a /bff/esg/sustentabilidade. Sem mock: pegada calculada de pesos e rotas reais. */
@Component({
  selector: 'app-sustentabilidade',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, DecimalPipe, ReactiveFormsModule, MatButtonModule, MatCardModule, MatDialogModule, MatFormFieldModule,
    MatIconModule, MatInputModule, MatMenuModule, MatPaginatorModule, MatProgressBarModule, MatSelectModule, MatSnackBarModule,
    MatSortModule, MatTableModule, MatTooltipModule, HasPermissionDirective],
  templateUrl: './sustentabilidade.component.html',
  styleUrls: ['./sustentabilidade.component.scss', './sustentabilidade.integracao.scss'],
})
export class SustentabilidadeComponent implements OnInit, AfterViewInit {
  private readonly api = inject(EsgHttpService);
  private readonly fb = inject(FormBuilder);
  private readonly snack = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  private readonly destroyRef = inject(DestroyRef);

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  readonly dataSource = new MatTableDataSource<OperacaoEsg>([]);
  readonly painel = signal<PainelEsg | null>(null);
  readonly certificacoes = signal<CertificacaoEsg[]>([]);
  readonly carregando = signal(false);
  readonly exportando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly total = signal(0);
  readonly hoje = new Date().toISOString().slice(0, 10);
  readonly tipoLabel: Record<string, string | undefined> = TIPO_CERT_LABEL;
  readonly tipos = Object.keys(TIPO_CERT_LABEL) as TipoCertificacaoEsg[];
  readonly rastreioLabel: Record<string, string | undefined> = RASTREIO_LABEL;
  readonly rastreios = Object.keys(RASTREIO_LABEL) as Rastreabilidade[];
  readonly fatiaLabel: Record<string, string | undefined> = FATIA_LABEL;
  readonly ratings = ['A', 'B', 'C', 'D', 'E'];
  readonly colunas = ['referencia', 'produto', 'destino', 'pegadaKg', 'rastreabilidade', 'certificacoes', 'rating'];
  readonly filtros = this.fb.nonNullable.group({ q: '', rating: '', rastreabilidade: '', certificacao: '' });

  ngOnInit(): void {
    this.dataSource.sortingDataAccessor = (o, col) => {
      switch (col) {
        case 'pegadaKg': return o.pegadaKg ?? -1;
        case 'rating': return o.score;
        case 'rastreabilidade': return o.itensRastreabilidade;
        case 'certificacoes': return o.certificacoes.length;
        default: return String((o as unknown as Record<string, unknown>)[col] ?? '').toLowerCase();
      }
    };
    this.filtros.valueChanges.pipe(debounceTime(300), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar());
    this.carregar();
    this.carregarCertificacoes();
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
  }

  carregar(): void {
    const f = this.filtros.getRawValue();
    this.carregando.set(true);
    this.erro.set(null);
    this.api.painel(f).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (p) => this.painel.set(p), error: () => this.painel.set(null) });
    this.api.operacoes(f).pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.dataSource.data = l; this.total.set(l.length); },
      error: (e: Error) => { this.dataSource.data = []; this.total.set(0); this.erro.set(e.message); },
    });
  }

  private carregarCertificacoes(): void {
    this.api.certificacoes().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => this.certificacoes.set(l), error: () => this.certificacoes.set([]),
    });
  }

  limpar(): void { this.filtros.reset(); }

  registrar(c?: CertificacaoEsg): void {
    this.dialog.open(RegistrarCertificacaoDialogComponent, { width: '760px', maxHeight: '90vh', data: { certificacao: c } })
      .afterClosed().subscribe((r) => {
        if (r) {
          this.snack.open(c ? 'Certificação atualizada.' : 'Certificação registrada.', 'OK', { duration: 3000 });
          this.carregarCertificacoes();
          this.carregar();
        }
      });
  }

  removerCert(c: CertificacaoEsg): void {
    if (!confirm(`Excluir a certificação ${TIPO_CERT_LABEL[c.tipo]} nº ${c.numero}?`)) return;
    this.api.remover(c.id).subscribe({
      next: () => { this.snack.open('Certificação excluída.', 'OK', { duration: 3000 }); this.carregarCertificacoes(); this.carregar(); },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  exportar(tipo: 'csv' | 'pdf'): void {
    this.exportando.set(true);
    this.api.relatorio(tipo, this.filtros.getRawValue()).pipe(finalize(() => this.exportando.set(false))).subscribe({
      next: (b) => baixarBlob(b, `esg-operacoes.${tipo}`),
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  corFatia(c: string): string { return COR_FATIA[c] ?? 'processing'; }

  classeRastreio(r: Rastreabilidade): string {
    return r === 'COMPLETA' ? 'trace-full' : r === 'PARCIAL' ? 'trace-partial' : 'trace-none';
  }

  detalhePegada(o: OperacaoEsg): string {
    if (o.pegadaKg === null) return 'Sem peso informado (packing list, BL, embarque ou itens em kg/t).';
    const fonte = FONTE_MASSA_LABEL[o.fonteMassa ?? ''] ?? '';
    return `Massa ${Math.round(o.massaKg ?? 0).toLocaleString('pt-BR')} kg (${fonte}). Produção ${Math.round(o.producaoKg ?? 0).toLocaleString('pt-BR')} kg`
      + `${o.fatorGenerico ? ' (fator genérico: NCM sem fator de referência)' : ''}; transporte ${Math.round(o.transporteKg ?? 0).toLocaleString('pt-BR')} kg`
      + ` (~${o.distanciaKm.toLocaleString('pt-BR')} km, ${o.modal ?? 'marítimo'}).`;
  }

  detalheRastreio(o: OperacaoEsg): string {
    const f = (ok: boolean, n: string) => `${ok ? '✔' : '✘'} ${n}`;
    return [f(o.temInvoice, 'Invoice'), f(o.temPackingList, 'Packing list'), f(o.temBl, 'BL'), f(o.temCertificado, 'Certificado')].join('  ');
  }

  vigente(c: CertificacaoEsg): boolean { return c.validoDe <= this.hoje && c.validoAte >= this.hoje; }
}
