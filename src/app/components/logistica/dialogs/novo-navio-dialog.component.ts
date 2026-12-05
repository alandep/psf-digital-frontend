import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';

import { NaviosHttpService, mensagemErroNavio } from '../../../services/logistics/navios-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import {
  NAVIO_TIPOS,
  NAVIO_TIPO_LABEL,
  NavioDetalhe,
  NavioEntrada,
  NavioTipo,
  UNIDADES_CAPACIDADE,
  UnidadeCapacidade,
} from '../../../../types/navios';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { IMO_INVALIDO_MENSAGEM, imoValidator } from '../../../shared/validators/imo.validator';

@Component({
  selector: 'app-novo-navio-dialog',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatDialogModule, MatButtonModule,
    MatFormFieldModule, MatInputModule, MatSelectModule, MatIconModule, MatProgressBarModule,
    InputMaskDirective, RefAutocompleteComponent,
  ],
  template: `
    <div class="dialog-wrapper">
      @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
      <div class="dialog-header">
        <mat-icon>directions_boat</mat-icon>
        <div>
          <h2>Rastrear Novo Navio</h2>
          <p>Adicionar embarcação ao monitoramento</p>
        </div>
      </div>
      <div class="dialog-body">
        @if (erro(); as msg) {
          <div class="form-error" role="alert"><mat-icon>error_outline</mat-icon><span>{{ msg }}</span></div>
        }
        <form [formGroup]="form" class="grid" (ngSubmit)="salvar()">
          <mat-form-field appearance="outline">
            <mat-label>Nome do navio</mat-label>
            <input matInput formControlName="name" maxlength="150" required>
            <mat-error>Informe o nome do navio.</mat-error>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Número IMO</mat-label>
            <input matInput formControlName="imoNumber" appMask="imo" inputmode="numeric" maxlength="7"
                   placeholder="0000000" autocomplete="off" required>
            @if (form.controls.imoNumber.hasError('required')) {
              <mat-error>Informe o número IMO.</mat-error>
            } @else if (form.controls.imoNumber.hasError('imoInvalido')) {
              <mat-error>{{ imoInvalidoMsg }}</mat-error>
            } @else if (form.controls.imoNumber.hasError('duplicado')) {
              <mat-error>IMO já cadastrado.</mat-error>
            }
          </mat-form-field>
          <app-ref-autocomplete label="Bandeira" formControlName="flagCode" [required]="true"
                                [options]="bandeiras()" [loading]="carregandoOpcoes()"
                                placeholder="Buscar país..."></app-ref-autocomplete>
          <mat-form-field appearance="outline">
            <mat-label>Tipo</mat-label>
            <mat-select formControlName="vesselType" required>
              @for (t of tipos; track t) { <mat-option [value]="t">{{ tipoLabel(t) }}</mat-option> }
            </mat-select>
            <mat-error>Informe o tipo.</mat-error>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Capacidade</mat-label>
            <input matInput type="number" min="1" step="1" formControlName="capacity" required>
            <mat-error>Informe uma capacidade maior que zero.</mat-error>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Unidade</mat-label>
            <mat-select formControlName="capacityUnit" required>
              @for (u of unidades; track u) { <mat-option [value]="u">{{ u }}</mat-option> }
            </mat-select>
          </mat-form-field>
          <app-ref-autocomplete label="Operador" formControlName="operatorId" [required]="true"
                                [options]="operadores()" [loading]="carregandoOpcoes()"
                                placeholder="Buscar operador..."></app-ref-autocomplete>
          <mat-form-field appearance="outline">
            <mat-label>Número da viagem</mat-label>
            <input matInput formControlName="voyageNumber" maxlength="50">
          </mat-form-field>
        </form>
      </div>
      <div class="dialog-footer">
        <button mat-button type="button" (click)="cancelar()" [disabled]="salvando()">Cancelar</button>
        <button mat-raised-button color="primary" type="button" [disabled]="form.invalid || salvando()" (click)="salvar()">
          Adicionar Navio
        </button>
      </div>
    </div>
  `,
  styles: [`
    .dialog-wrapper { display: flex; flex-direction: column; max-height: 90vh; }
    .dialog-header { display: flex; align-items: center; gap: 16px; padding: 24px 24px 16px; border-bottom: 1px solid #e0e0e0; mat-icon { font-size: 32px; width: 32px; height: 32px; color: #37474f; } h2 { margin: 0; font-size: 1.3rem; } p { margin: 4px 0 0; color: #666; font-size: 0.85rem; } }
    .dialog-body { flex: 1; padding: 24px; overflow-y: auto; }
    .grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); column-gap: 16px; }
    .form-error { display: flex; align-items: center; gap: 8px; padding: 12px 16px; margin-bottom: 12px; border-radius: 8px; background: #fdecea; color: #b71c1c; }
    .dialog-footer { display: flex; justify-content: flex-end; gap: 12px; padding: 16px 24px; flex-shrink: 0; background: #fafafa; border-top: 1px solid #e0e0e0; }
    @media (max-width: 600px) { .grid { grid-template-columns: minmax(0, 1fr); } }
  `]
})
export class NovoNavioDialogComponent implements OnInit {
  private readonly dialogRef = inject(MatDialogRef<NovoNavioDialogComponent, NavioDetalhe>);
  private readonly svc = inject(NaviosHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly tipos: readonly NavioTipo[] = NAVIO_TIPOS;
  readonly unidades: readonly UnidadeCapacidade[] = UNIDADES_CAPACIDADE;
  readonly imoInvalidoMsg = IMO_INVALIDO_MENSAGEM;

  readonly bandeiras = signal<RefOption[]>([]);
  readonly operadores = signal<RefOption[]>([]);
  readonly carregandoOpcoes = signal(true);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);

  readonly form = new FormGroup({
    name: new FormControl<string>('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(150)] }),
    imoNumber: new FormControl<string>('', { nonNullable: true, validators: [Validators.required, imoValidator] }),
    flagCode: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    vesselType: new FormControl<NavioTipo | ''>('', { nonNullable: true, validators: [Validators.required] }),
    capacity: new FormControl<number | null>(null, [Validators.required, Validators.min(1)]),
    capacityUnit: new FormControl<UnidadeCapacidade>('DWT', { nonNullable: true, validators: [Validators.required] }),
    operatorId: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    voyageNumber: new FormControl<string>('', { nonNullable: true }),
  });

  ngOnInit(): void {
    let pendentes = 2;
    const fim = () => { if (--pendentes === 0) this.carregandoOpcoes.set(false); };
    const falha = (e: unknown) => {
      this.erro.set(mensagemErroNavio(e));
      fim();
    };
    this.svc.paisesBandeira().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.bandeiras.set(l); fim(); },
      error: falha,
    });
    this.svc.operadores().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.operadores.set(l); fim(); },
      error: falha,
    });
  }

  tipoLabel(t: NavioTipo): string {
    return NAVIO_TIPO_LABEL[t] ?? t;
  }

  salvar(): void {
    if (this.salvando()) return;
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const req: NavioEntrada = {
      name: v.name.trim(),
      imoNumber: v.imoNumber,
      flagCode: v.flagCode,
      vesselType: v.vesselType as NavioTipo,
      capacity: Number(v.capacity),
      capacityUnit: v.capacityUnit,
      operatorId: v.operatorId,
      voyageNumber: v.voyageNumber.trim() || null,
    };
    this.salvando.set(true);
    this.erro.set(null);
    this.svc.criar(req).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (n) => {
        this.salvando.set(false);
        this.dialogRef.close(n);
      },
      error: (e: Error & { status?: number }) => {
        this.salvando.set(false);
        if (e.status === 409) this.form.controls.imoNumber.setErrors({ duplicado: true });
        this.erro.set(e.message || mensagemErroNavio(e));
      },
    });
  }

  cancelar(): void {
    this.dialogRef.close();
  }
}
