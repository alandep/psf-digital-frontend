import { Component, DestroyRef, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, Validators, ReactiveFormsModule } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogRef, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { of, startWith } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { MarketQuoteService } from '../../../../services/market/market-quote.service';
import { bindLiveRate } from '../../../../services/market/live-rate';
import { SimuladorHttpService } from '../../../../services/rentabilidade/simulador-http.service';
import { ReferenciasHttpService } from '../../../../services/referencias/referencias-http.service';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { aplicarErrosCampos } from '../../../../services/http-erro';
import { Cenario } from '../../../../../types/rentabilidade-cenarios';

/** Novo/editar cenário: o servidor calcula receita, custo, margem e risco a partir das premissas informadas. */
@Component({
  selector: 'app-novo-cenario-dialog',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatButtonModule,
    MatIconModule,
    RefAutocompleteComponent
  ],
  templateUrl: './novo-cenario-dialog.component.html',
  styleUrls: ['./novo-cenario-dialog.component.scss']
})
export class NovoCenarioDialogComponent implements OnInit {
  private dialogRef = inject(MatDialogRef<NovoCenarioDialogComponent>);
  private fb = inject(FormBuilder);
  private market = inject(MarketQuoteService);
  private destroyRef = inject(DestroyRef);
  private service = inject(SimuladorHttpService);
  private referencias = inject(ReferenciasHttpService);
  readonly data: { cenario?: Cenario } | null = inject(MAT_DIALOG_DATA, { optional: true });
  taxaInfo = '';
  erro: string | null = null;
  salvando = false;

  form: FormGroup;
  tipos = [
    { v: 'BASE', n: 'Base' },
    { v: 'OTIMISTA', n: 'Otimista' },
    { v: 'CONSERVADOR', n: 'Conservador' },
    { v: 'ADVERSO', n: 'Adverso' }
  ];
  produtos: RefOption[] = [];
  paises: RefOption[] = [];
  moedas: RefOption[] = [];

  constructor() {
    const c = this.data?.cenario;
    this.form = this.fb.group({
      name: [c?.name ?? '', [Validators.required, Validators.minLength(3)]],
      tipo: [c?.tipo ?? 'BASE', Validators.required],
      description: [c?.description ?? ''],
      productId: [c?.productId ?? '', Validators.required],
      country: [c?.country ?? '', Validators.required],
      currency: [c?.currency ?? 'USD', Validators.required],
      volume: [c?.volume ?? null, [Validators.required, Validators.min(0.001)]],
      productPrice: [c?.productPrice ?? null, [Validators.required, Validators.min(0.0001)]],
      exchangeRate: [c?.exchangeRate ?? null, [Validators.required, Validators.min(0.0001)]],
      freightCost: [c?.freightCost ?? 0, Validators.min(0)],
      productCost: [c?.productCost ?? 0, Validators.min(0)],
      otherCosts: [c?.otherCosts ?? 0, Validators.min(0)]
    });
    if (!c) {
      bindLiveRate(this.market, this.form.get('exchangeRate')!,
        this.form.get('currency')!.valueChanges.pipe(startWith(this.form.get('currency')!.value)), this.destroyRef,
        (m) => (this.taxaInfo = m));
    }
  }

  ngOnInit(): void {
    this.service.opcoesProdutos().pipe(catchError(() => of([]))).subscribe((p) => (this.produtos = p));
    this.referencias.paises().pipe(catchError(() => of([]))).subscribe((p) => (this.paises = p));
    this.referencias.moedas().pipe(catchError(() => of([]))).subscribe((m) => (this.moedas = m));
  }

  /** Prévia local (o servidor recalcula ao salvar). */
  get previa(): { receita: number; custo: number; margemPct: number } {
    const v = this.form.getRawValue();
    const receita = (Number(v.volume) || 0) * (Number(v.productPrice) || 0);
    const custo = (Number(v.freightCost) || 0) + (Number(v.productCost) || 0) + (Number(v.otherCosts) || 0);
    return { receita, custo, margemPct: receita ? Math.round(((receita - custo) / receita) * 1000) / 10 : 0 };
  }

  cancel(): void {
    this.dialogRef.close(null);
  }

  save(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const c = this.data?.cenario;
    this.salvando = true;
    this.erro = null;
    this.service.salvarCenario(c?.id ?? null, { ...this.form.getRawValue(), version: c?.version }).subscribe({
      next: (r) => this.dialogRef.close(r),
      error: (e: Error) => {
        this.salvando = false;
        const msgs = aplicarErrosCampos(this.form, e, { name: 'Nome', product: 'Produto', country: 'País', volume: 'Volume' });
        this.erro = msgs.length ? msgs.join(' · ') : e.message;
      }
    });
  }
}
