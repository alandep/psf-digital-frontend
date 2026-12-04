import { Component, OnInit, inject } from '@angular/core';
import { CommonModule, DecimalPipe } from '@angular/common';
import {
  AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressBarModule } from '@angular/material/progress-bar';

import { TransportadorasHttpService } from '../../../../services/logistics/transportadoras-http.service';
import { PortosHttpService } from '../../../../services/logistics/portos-http.service';
import { ReferenciasHttpService } from '../../../../services/referencias/referencias-http.service';
import { ProdutoHttpService } from '../../../../services/produto/produto-http.service';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { Indicador } from '../../../../../types/indicador';
import {
  ModalType, TransportadoraSimulacaoRequest, TransportadoraSimulacaoResultado
} from '../../../../../types/transportadoras';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import { isoToBrText, toIsoDate } from '../../../../shared/date/date-utils';
import { MODAIS_TRANSPORTADORA } from '../transportadora-form-dialog-novo/transportadora-form-dialog-novo.component';

function hoje(): Date {
  const n = new Date();
  return new Date(n.getFullYear(), n.getMonth(), n.getDate());
}

/** Campo_Data: obrigatório, data válida e não pode estar no passado. */
function dataNaoPassada(c: AbstractControl): ValidationErrors | null {
  const v = c.value as Date | null;
  if (!v) return null;
  if (!(v instanceof Date) || isNaN(v.getTime())) return { dataInvalida: true };
  const d = new Date(v.getFullYear(), v.getMonth(), v.getDate());
  return d < hoje() ? { dataPassada: true } : null;
}

@Component({
  selector: 'app-transportadora-simulacao',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatButtonModule, MatDatepickerModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatSelectModule, MatProgressBarModule, RefAutocompleteComponent
  ],
  providers: [...PT_BR_DATE_PROVIDERS, DecimalPipe],
  template: `
    <h2 class="titulo">Simulação de Transporte com IA</h2>
    <mat-progress-bar *ngIf="simulando" mode="indeterminate"></mat-progress-bar>
    <form [formGroup]="form" (ngSubmit)="simular()" class="grade">
      <app-ref-autocomplete label="Origem" formControlName="origin" [options]="portos" [required]="true"
                            [loading]="carregandoOpcoes" placeholder="Buscar porto..."></app-ref-autocomplete>
      <app-ref-autocomplete label="Destino" formControlName="destination" [options]="portos" [required]="true"
                            [loading]="carregandoOpcoes" placeholder="Buscar porto..."></app-ref-autocomplete>
      <app-ref-autocomplete label="Produto" formControlName="product" [options]="produtos" [required]="true"
                            [loading]="carregandoOpcoes" placeholder="Buscar produto..."></app-ref-autocomplete>
      <mat-form-field appearance="outline">
        <mat-label>Quantidade (ton)</mat-label>
        <input matInput type="number" min="0" step="any" formControlName="quantity" required>
        <mat-error>Informe uma quantidade maior que zero</mat-error>
      </mat-form-field>
      <mat-form-field appearance="outline">
        <mat-label>Modal</mat-label>
        <mat-select formControlName="modal" required>
          <mat-option *ngFor="let m of modais" [value]="m">{{ m }}</mat-option>
        </mat-select>
        <mat-error>Informe o modal</mat-error>
      </mat-form-field>
      <app-ref-autocomplete label="Incoterm" formControlName="incoterm" [options]="incoterms"
                            [loading]="carregandoOpcoes" placeholder="Buscar incoterm..."></app-ref-autocomplete>
      <mat-form-field appearance="outline">
        <mat-label>Data desejada</mat-label>
        <input matInput [matDatepicker]="picker" [min]="minData" formControlName="desiredDate" placeholder="dd/mm/aaaa"
               (click)="picker.open()" required>
        <mat-datepicker-toggle matIconSuffix [for]="picker"></mat-datepicker-toggle>
        <mat-datepicker #picker></mat-datepicker>
        <mat-error>{{ form.controls.desiredDate.hasError('dataPassada') ? 'A data não pode estar no passado' : 'Informe uma data válida (dd/mm/aaaa)' }}</mat-error>
      </mat-form-field>
      <div class="acoes">
        <button mat-flat-button color="primary" type="submit" [disabled]="form.invalid || simulando">
          <mat-icon>auto_awesome</mat-icon> Simular
        </button>
      </div>
    </form>

    <p class="erro" *ngIf="erro" role="alert">{{ erro }}</p>

    <section class="resultado" *ngIf="resultado as r">
      <p class="vazio" *ngIf="r.semDados">
        Histórico insuficiente para simular este transporte.
        <span *ngIf="r.motivo">{{ r.motivo }}</span>
      </p>
      <ng-container *ngIf="!r.semDados">
        <div class="metricas">
          <div class="metrica destaque"><span>Transportadora recomendada</span><strong>{{ r.bestCarrier || 'Sem dados' }}</strong></div>
          <div class="metrica"><span>Modal</span><strong>{{ form.controls.modal.value }}</strong></div>
          <div class="metrica"><span>Custo estimado</span><strong>{{ ind(r.estimatedCost, '', '1.2-2', 'R$ ') }}</strong></div>
          <div class="metrica"><span>Prazo</span><strong>{{ ind(r.estimatedTime, ' dias', '1.0-1') }}</strong></div>
          <div class="metrica"><span>ETA</span><strong>{{ r.eta ? isoBr(r.eta) : 'Sem dados' }}</strong></div>
          <div class="metrica"><span>Amostra</span><strong>{{ r.sampleSize }} embarques</strong></div>
        </div>

        <h3>Ranking</h3>
        <div class="rolagem">
          <table class="tabela">
            <thead><tr><th>#</th><th>Transportadora</th><th>SLA</th><th>Custo/ton</th><th>Amostra</th></tr></thead>
            <tbody>
              <tr *ngFor="let i of r.ranking">
                <td>{{ i.position }}</td>
                <td>{{ i.carrierName }}</td>
                <td>{{ num(i.sla, '1.0-1') }}%</td>
                <td [title]="i.costPerTon.motivo || ''">{{ ind(i.costPerTon, '', '1.2-2', 'R$ ') }}</td>
                <td>{{ i.sampleSize }}</td>
              </tr>
            </tbody>
          </table>
        </div>

        <div class="ia" *ngIf="r.aiExplanation">
          <span class="selo">Gerado por IA</span>
          <p>{{ r.aiExplanation }}</p>
        </div>
        <p class="vazio" *ngIf="!r.aiExplanation && r.aiUnavailableReason">IA indisponível: {{ r.aiUnavailableReason }}</p>
      </ng-container>
    </section>
  `,
  styles: [`
    :host { display: block; }
    .grade { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: 0 16px; }
    .acoes { grid-column: 1 / -1; display: flex; justify-content: flex-end; }
    .erro { color: #b3261e; }
    .resultado { margin-top: 16px; }
    .metricas { display: grid; grid-template-columns: repeat(auto-fit, minmax(170px, 1fr)); gap: 12px; }
    .metrica { display: flex; flex-direction: column; background: #f6f8fb; padding: 10px; border-radius: 8px; }
    .metrica.destaque { background: #e8f1ff; }
    .metrica span { font-size: 12px; color: #5f6b7a; }
    .metrica strong { font-size: 17px; }
    .tabela { width: 100%; border-collapse: collapse; font-size: 13px; }
    .tabela th, .tabela td { text-align: left; padding: 6px 8px; border-bottom: 1px solid #e3e8ef; }
    .rolagem { overflow-x: auto; }
    .vazio { color: #5f6b7a; }
    .ia { background: #f4f0ff; border-radius: 8px; padding: 10px 12px; margin-top: 12px; }
    .selo { display: inline-block; font-size: 11px; background: #6c4fd1; color: #fff; padding: 1px 8px; border-radius: 10px; }
  `]
})
export class TransportadoraSimulacaoComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly svc = inject(TransportadorasHttpService);
  private readonly portosSvc = inject(PortosHttpService);
  private readonly refs = inject(ReferenciasHttpService);
  private readonly produtoSvc = inject(ProdutoHttpService);
  private readonly decimal = inject(DecimalPipe);

  readonly modais = MODAIS_TRANSPORTADORA;
  readonly minData = hoje();

  portos: RefOption[] = [];
  produtos: RefOption[] = [];
  incoterms: RefOption[] = [];
  carregandoOpcoes = false;
  simulando = false;
  erro = '';
  resultado: TransportadoraSimulacaoResultado | null = null;

  readonly form = this.fb.group({
    origin: this.fb.nonNullable.control('', Validators.required),
    destination: this.fb.nonNullable.control('', Validators.required),
    product: this.fb.nonNullable.control('', Validators.required),
    quantity: this.fb.control<number | null>(null, [Validators.required, Validators.min(0.0001)]),
    modal: this.fb.control<ModalType | null>(null, Validators.required),
    incoterm: this.fb.nonNullable.control(''),
    desiredDate: this.fb.control<Date | null>(null, [Validators.required, dataNaoPassada])
  });

  ngOnInit(): void {
    this.carregandoOpcoes = true;
    this.portosSvc.opcoes().subscribe({
      // value = id (UUID) do porto do Tenant; o nome é apenas o rótulo.
      next: (l) => (this.portos = (l ?? []).map((p) => ({ value: p.id, nome: p.name, codigo: p.unLocode ?? null }))),
      error: () => (this.portos = [])
    });
    // value = id do cadastro de produtos; o nome é apenas o rótulo.
    this.produtoSvc.listar().subscribe({
      next: (l) => (this.produtos = (l ?? [])
        .filter((p) => !!p.name)
        .map((p) => ({ value: p.id, nome: p.name as string, codigo: p.ncm }))),
      error: () => (this.produtos = [])
    });
    this.refs.incoterms().subscribe({
      next: (l) => { this.incoterms = l; this.carregandoOpcoes = false; },
      error: () => { this.incoterms = []; this.carregandoOpcoes = false; }
    });
  }

  simular(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const iso = toIsoDate(v.desiredDate);
    if (!iso) return;
    const req: TransportadoraSimulacaoRequest = {
      origin: v.origin,
      destination: v.destination,
      product: v.product,
      quantity: Number(v.quantity),
      modal: v.modal as ModalType,
      incoterm: v.incoterm || undefined,
      desiredDate: iso
    };
    this.simulando = true;
    this.erro = '';
    this.resultado = null;
    this.svc.simular(req).subscribe({
      next: (r) => { this.resultado = r; this.simulando = false; },
      error: (e: Error) => { this.erro = e.message; this.simulando = false; }
    });
  }

  isoBr(iso: string): string {
    return isoToBrText(iso) || 'Sem dados';
  }

  num(v: number | null | undefined, fmt: string): string {
    return v === null || v === undefined ? 'Sem dados' : (this.decimal.transform(v, fmt, 'pt-BR') ?? '');
  }

  ind(i: Indicador<number> | null | undefined, sufixo = '', fmt = '1.0-2', prefixo = ''): string {
    if (!i || i.semDados || i.valor === null || i.valor === undefined) return 'Sem dados';
    return `${prefixo}${this.decimal.transform(i.valor, fmt, 'pt-BR') ?? ''}${sufixo}`;
  }
}
