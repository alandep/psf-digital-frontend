import { Component, OnInit, OnDestroy, ViewChild, inject, AfterViewInit, DestroyRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, Validators, ReactiveFormsModule } from '@angular/forms';
import { Subject, takeUntil, startWith } from 'rxjs';

// Angular Material
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule, MatTableDataSource } from '@angular/material/table';
import { MatPaginatorModule, MatPaginator } from '@angular/material/paginator';
import { MatSortModule, MatSort } from '@angular/material/sort';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatDividerModule } from '@angular/material/divider';
import { MatTooltipModule } from '@angular/material/tooltip';

// Services and Types
import { MatExpansionModule } from '@angular/material/expansion';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { forkJoin, of } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { MarketQuoteService } from '../../../services/market/market-quote.service';
import { bindLiveRate } from '../../../services/market/live-rate';
import { SimulacaoHistorico } from '../../../../types/simulador-rentabilidade';
import { SimuladorHttpService, SimulacaoResposta } from '../../../services/rentabilidade/simulador-http.service';
import { ReferenciasHttpService } from '../../../services/referencias/referencias-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { aplicarErrosCampos } from '../../../services/http-erro';
@Component({
  selector: 'app-simulador',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatCardModule,
    MatButtonModule,
    MatIconModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    MatPaginatorModule,
    MatSortModule,
    MatProgressBarModule,
    MatProgressSpinnerModule,
    MatDividerModule,
    MatTooltipModule,
    MatExpansionModule,
    MatSnackBarModule,
    RefAutocompleteComponent
  ],
  templateUrl: './simulador.component.html',
  styleUrls: ['./simulador.component.scss']
})
export class SimuladorComponent implements OnInit, OnDestroy, AfterViewInit {
  private simuladorService = inject(SimuladorHttpService);
  private referencias = inject(ReferenciasHttpService);
  private market = inject(MarketQuoteService);
  private snackBar = inject(MatSnackBar);
  private destroyRef = inject(DestroyRef);
  taxaInfo = '';
  private fb = inject(FormBuilder);
  private destroy$ = new Subject<void>();

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  simulacaoForm!: FormGroup;
  result: SimulacaoResposta | null = null;
  analise: { texto: string; origem: string; aviso?: string } | null = null;
  analisando = false;
  erro: string | null = null;
  simulating = false;
  loading = true;

  dataSource = new MatTableDataSource<SimulacaoHistorico>();
  displayedColumns: string[] = ['date', 'product', 'country', 'volume', 'receita', 'margem', 'margemPercent'];

  products: RefOption[] = [];
  countries: RefOption[] = [];
  ports: RefOption[] = [];
  currencies: RefOption[] = [];
  incoterms: RefOption[] = [];
  units = ['ton', 'kg', 'saca', 'm³', 'un'];

  ngOnInit(): void {
    this.simulacaoForm = this.fb.group({
      product: ['', Validators.required],
      volume: [null, [Validators.required, Validators.min(0.001)]],
      unit: ['ton', Validators.required],
      pricePerUnit: [null, [Validators.required, Validators.min(0.01)]],
      currency: ['USD', Validators.required],
      incoterm: ['FOB', Validators.required],
      originPort: [''],
      destinationCountry: ['', Validators.required],
      exchangeRate: [null, [Validators.min(0.0001)]],
      comissaoPct: [null, [Validators.min(0), Validators.max(100)]],
      financeiroPct: [null, [Validators.min(0), Validators.max(100)]],
      custoProduto: [null, Validators.min(0)],
      custoLogistico: [null, Validators.min(0)],
      custoPortuario: [null, Validators.min(0)],
      custoSeguro: [null, Validators.min(0)],
      custoImpostos: [null, Validators.min(0)]
    });

    // Taxa sugerida = cotação real da moeda escolhida (editável); vazia = PTAX de venda do BCB no servidor.
    bindLiveRate(this.market, this.simulacaoForm.get('exchangeRate')!,
      this.simulacaoForm.get('currency')!.valueChanges.pipe(startWith(this.simulacaoForm.get('currency')!.value)),
      this.destroyRef, (m) => (this.taxaInfo = m));

    const seguro = <T>(o: import('rxjs').Observable<T[]>) => o.pipe(catchError(() => of([] as T[])));
    forkJoin({
      produtos: seguro(this.simuladorService.opcoesProdutos()),
      paises: seguro(this.referencias.paises()),
      portos: seguro(this.referencias.portos('ORIGEM')),
      moedas: seguro(this.referencias.moedas()),
      incoterms: seguro(this.referencias.incoterms())
    }).subscribe((r) => {
      this.products = r.produtos;
      this.countries = r.paises;
      this.ports = r.portos;
      this.currencies = r.moedas;
      this.incoterms = r.incoterms;
    });
    this.loadHistorico();
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  private loadHistorico(): void {
    this.simuladorService.historico()
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (historico) => {
          this.dataSource.data = historico;
          this.loading = false;
        },
        error: (e: Error) => {
          this.loading = false;
          this.snackBar.open(e.message, 'Fechar', { duration: 5000 });
        }
      });
  }

  /** Cálculo no servidor: custos informados ou estimados pelo histórico real; resultado gravado no histórico. */
  simular(): void {
    if (this.simulacaoForm.invalid) return;
    this.simulating = true;
    this.result = null;
    this.analise = null;
    this.erro = null;
    const v = this.simulacaoForm.getRawValue();
    const n = (x: unknown) => (x === null || x === '' || x === undefined ? null : Number(x));
    this.simuladorService
      .simular({
        productId: v.product,
        volume: Number(v.volume),
        unit: v.unit,
        pricePerUnit: Number(v.pricePerUnit),
        currency: v.currency,
        incoterm: v.incoterm,
        originPort: v.originPort,
        destinationCountry: v.destinationCountry,
        exchangeRate: n(v.exchangeRate),
        comissaoPct: n(v.comissaoPct),
        financeiroPct: n(v.financeiroPct),
        custos: {
          produto: n(v.custoProduto),
          logistico: n(v.custoLogistico),
          portuario: n(v.custoPortuario),
          seguro: n(v.custoSeguro),
          impostos: n(v.custoImpostos),
          financeiro: null,
          comissoes: null
        }
      })
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (r) => {
          this.result = r;
          this.simulating = false;
          this.loadHistorico();
        },
        error: (e: Error) => {
          this.simulating = false;
          const msgs = aplicarErrosCampos(this.simulacaoForm, e, { product: 'Produto', exchangeRate: 'Câmbio', destinationCountry: 'Destino' });
          this.erro = msgs.length ? msgs.join(' · ') : e.message;
        }
      });
  }

  /** Comentário do Gemini sobre riscos e alavancas de margem desta simulação. */
  analisar(): void {
    if (!this.result) return;
    this.analisando = true;
    this.simuladorService.analisar(this.result.id).subscribe({
      next: (a) => {
        this.analise = a;
        this.analisando = false;
      },
      error: (e: Error) => {
        this.analisando = false;
        this.snackBar.open(e.message, 'Fechar', { duration: 5000 });
      }
    });
  }

  formatCurrency(value: number): string {
    return new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' }).format(value ?? 0);
  }
}