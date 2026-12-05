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

import {
  ContainerOpcaoTipo,
  ContainersHttpService,
  containerErrorMessage,
} from '../../../services/logistics/containers-http.service';
import { LogisticsHttpService } from '../../../services/logistics/logistics-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import {
  CONTAINER_SIZE_VALUES,
  ContainerDetalhe,
  ContainerEntrada,
  ContainerSize,
  EQUIPMENT_TYPE_VALUES,
  EquipmentType,
} from '../../../../types/containers';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { iso6346Validator, normalizeContainerNumber } from '../../../shared/validators/iso6346';

const TIPO_LABELS: Record<EquipmentType, string> = {
  DRY: 'Dry',
  REEFER: 'Reefer',
  OPEN_TOP: 'Open Top',
  FLAT_RACK: 'Flat Rack',
  TANK: 'Tank',
};

/** Campos preenchidos pelo embarque e travados (somente leitura) enquanto ele estiver selecionado. */
const CAMPOS_DO_EMBARQUE = ['vesselId', 'bookingNumber', 'shipperId', 'consigneeId', 'commodityId', 'originPortId', 'destinationPortId'] as const;

@Component({
  selector: 'app-novo-container-dialog',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatDialogModule, MatButtonModule,
    MatFormFieldModule, MatInputModule, MatSelectModule, MatIconModule, MatProgressBarModule,
    InputMaskDirective, RefAutocompleteComponent,
  ],
  template: `
    <div class="dialog-wrapper">
      @if (salvando() || carregandoEmbarque()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
      <div class="dialog-header">
        <mat-icon>inventory_2</mat-icon>
        <div>
          <h2>Novo Container</h2>
          <p>Adicionar container ao rastreamento</p>
        </div>
      </div>
      <div class="dialog-body">
        @if (erro(); as msg) {
          <div class="form-error" role="alert"><mat-icon>error_outline</mat-icon><span>{{ msg }}</span></div>
        }
        <form [formGroup]="form" class="dialog-form" (ngSubmit)="salvar()">
          <section>
            <h3>Identificação</h3>
            <div class="grid">
              <mat-form-field appearance="outline">
                <mat-label>Número do Container</mat-label>
                <input matInput formControlName="containerNumber" appMask="container" placeholder="AAAA 0000000"
                       maxlength="12" autocomplete="off" required>
                @if (form.controls.containerNumber.hasError('required')) {
                  <mat-error>Informe o número do container.</mat-error>
                } @else if (form.controls.containerNumber.hasError('iso6346')) {
                  <mat-error>Número de container inválido</mat-error>
                }
              </mat-form-field>
              <mat-form-field appearance="outline">
                <mat-label>Tamanho</mat-label>
                <mat-select formControlName="size" required>
                  @for (s of sizes; track s) { <mat-option [value]="s">{{ s }}</mat-option> }
                </mat-select>
                <mat-error>Informe o tamanho.</mat-error>
              </mat-form-field>
              <mat-form-field appearance="outline">
                <mat-label>Tipo</mat-label>
                <mat-select formControlName="equipmentType" required>
                  @for (t of types; track t) { <mat-option [value]="t">{{ tipoLabel(t) }}</mat-option> }
                </mat-select>
                <mat-error>Informe o tipo.</mat-error>
              </mat-form-field>
            </div>
          </section>

          <section>
            <h3>Embarque e viagem</h3>
            <div class="grid">
              <app-ref-autocomplete class="span-all" label="Embarque" formControlName="shipmentId"
                                    [options]="opcoes()['embarques']" [loading]="carregandoOpcoes()"
                                    placeholder="Buscar embarque (opcional)..."></app-ref-autocomplete>
              <app-ref-autocomplete label="Navio" formControlName="vesselId" [required]="true"
                                    [options]="opcoes()['navios']" [loading]="carregandoOpcoes()"
                                    placeholder="Buscar navio..."></app-ref-autocomplete>
              <mat-form-field appearance="outline">
                <mat-label>Booking</mat-label>
                <input matInput formControlName="bookingNumber" required>
                <mat-error>Informe o booking.</mat-error>
              </mat-form-field>
              <app-ref-autocomplete label="BL" formControlName="billOfLadingId"
                                    [options]="opcoes()['bls']" [loading]="carregandoOpcoes()"
                                    placeholder="Buscar BL..."></app-ref-autocomplete>
              <app-ref-autocomplete label="Origem" formControlName="originPortId"
                                    [options]="opcoes()['portos']" [loading]="carregandoOpcoes()"
                                    placeholder="Buscar porto..."></app-ref-autocomplete>
              <app-ref-autocomplete label="Destino" formControlName="destinationPortId"
                                    [options]="opcoes()['portos']" [loading]="carregandoOpcoes()"
                                    placeholder="Buscar porto..."></app-ref-autocomplete>
            </div>
          </section>

          <section>
            <h3>Carga e partes</h3>
            <div class="grid">
              <app-ref-autocomplete label="Commodity" formControlName="commodityId" [required]="true"
                                    [options]="opcoes()['produtos']" [loading]="carregandoOpcoes()"
                                    placeholder="Buscar produto..."></app-ref-autocomplete>
              <app-ref-autocomplete label="Shipper" formControlName="shipperId" [required]="true"
                                    [options]="opcoes()['clientes']" [loading]="carregandoOpcoes()"
                                    placeholder="Buscar cliente..."></app-ref-autocomplete>
              <app-ref-autocomplete label="Consignee" formControlName="consigneeId" [required]="true"
                                    [options]="opcoes()['clientes']" [loading]="carregandoOpcoes()"
                                    placeholder="Buscar cliente..."></app-ref-autocomplete>
              <mat-form-field appearance="outline">
                <mat-label>Peso bruto (kg)</mat-label>
                <input matInput type="number" min="0" step="0.01" formControlName="grossWeight">
                <mat-error>O peso não pode ser negativo.</mat-error>
              </mat-form-field>
              <mat-form-field appearance="outline">
                <mat-label>Selo</mat-label>
                <input matInput formControlName="sealNumber">
              </mat-form-field>
            </div>
          </section>

          <section>
            <h3>Demurrage e detention</h3>
            <div class="grid">
              <mat-form-field appearance="outline">
                <mat-label>Free Days</mat-label>
                <input matInput type="number" min="0" step="1" formControlName="freeDays" required>
                <mat-error>Informe Free Days (zero ou mais).</mat-error>
              </mat-form-field>
              <mat-form-field appearance="outline">
                <mat-label>Taxa Demurrage (USD/dia)</mat-label>
                <input matInput type="number" min="0" step="0.01" formControlName="demurrageDailyRate" required>
                <mat-error>Informe a taxa (zero ou mais).</mat-error>
              </mat-form-field>
              <span class="spacer"></span>
              <mat-form-field appearance="outline">
                <mat-label>Taxa Detention (USD/dia)</mat-label>
                <input matInput type="number" min="0" step="0.01" formControlName="detentionDailyRate">
                <mat-error>A taxa não pode ser negativa.</mat-error>
              </mat-form-field>
              <mat-form-field appearance="outline">
                <mat-label>Free Days Detention</mat-label>
                <input matInput type="number" min="0" step="1" formControlName="detentionFreeDays">
                <mat-error>Free Days não pode ser negativo.</mat-error>
              </mat-form-field>
            </div>
          </section>
        </form>
      </div>
      <div class="dialog-footer">
        <button mat-button type="button" (click)="cancelar()" [disabled]="salvando()">Cancelar</button>
        <button mat-raised-button color="primary" type="button" [disabled]="form.invalid || salvando()" (click)="salvar()">
          Adicionar Container
        </button>
      </div>
    </div>
  `,
  styles: [`
    .dialog-wrapper { display: flex; flex-direction: column; max-height: 90vh; }
    .dialog-header { display: flex; align-items: center; gap: 16px; padding: 24px 24px 16px; border-bottom: 1px solid #e0e0e0; mat-icon { font-size: 32px; width: 32px; height: 32px; color: #5d4037; } h2 { margin: 0; font-size: 1.3rem; } p { margin: 4px 0 0; color: #666; font-size: 0.85rem; } }
    .dialog-body { flex: 1; padding: 16px 24px; overflow-y: auto; }
    .dialog-form { display: flex; flex-direction: column; gap: 8px; }
    section h3 { margin: 8px 0 12px; font-size: 0.95rem; font-weight: 600; color: #5d4037; }
    .grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); column-gap: 16px; }
    .grid .span-all { grid-column: 1 / -1; }
    .grid .spacer { display: block; }
    .form-error { display: flex; align-items: center; gap: 8px; padding: 12px 16px; margin-bottom: 12px; border-radius: 8px; background: #fdecea; color: #b71c1c; }
    .dialog-footer { display: flex; justify-content: flex-end; gap: 12px; padding: 16px 24px; flex-shrink: 0; background: #fafafa; border-top: 1px solid #e0e0e0; }
    @media (max-width: 960px) { .grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
    @media (max-width: 600px) { .grid { grid-template-columns: minmax(0, 1fr); } .grid .spacer { display: none; } }
  `]
})
export class NovoContainerDialogComponent implements OnInit {
  private readonly dialogRef = inject(MatDialogRef<NovoContainerDialogComponent, ContainerDetalhe>);
  private readonly svc = inject(ContainersHttpService);
  private readonly embarques = inject(LogisticsHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly sizes: readonly ContainerSize[] = CONTAINER_SIZE_VALUES;
  readonly types: readonly EquipmentType[] = EQUIPMENT_TYPE_VALUES;

  readonly opcoes = signal<Record<string, RefOption[]>>({});
  readonly carregandoOpcoes = signal(true);
  readonly carregandoEmbarque = signal(false);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);

  readonly form = new FormGroup({
    containerNumber: new FormControl<string>('', { nonNullable: true, validators: [Validators.required, iso6346Validator()] }),
    size: new FormControl<ContainerSize | ''>('', { nonNullable: true, validators: [Validators.required] }),
    equipmentType: new FormControl<EquipmentType | ''>('', { nonNullable: true, validators: [Validators.required] }),
    shipmentId: new FormControl<string>('', { nonNullable: true }),
    vesselId: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    bookingNumber: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    billOfLadingId: new FormControl<string>('', { nonNullable: true }),
    commodityId: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    shipperId: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    consigneeId: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    originPortId: new FormControl<string>('', { nonNullable: true }),
    destinationPortId: new FormControl<string>('', { nonNullable: true }),
    grossWeight: new FormControl<number | null>(null, [Validators.min(0)]),
    sealNumber: new FormControl<string>('', { nonNullable: true }),
    freeDays: new FormControl<number | null>(null, [Validators.required, Validators.min(0)]),
    demurrageDailyRate: new FormControl<number | null>(null, [Validators.required, Validators.min(0)]),
    detentionDailyRate: new FormControl<number | null>(null, [Validators.min(0)]),
    detentionFreeDays: new FormControl<number | null>(null, [Validators.min(0)]),
  });

  ngOnInit(): void {
    this.carregarOpcoes();
    this.form.controls.shipmentId.valueChanges
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((id) => this.aoSelecionarEmbarque(id));
  }

  tipoLabel(t: EquipmentType): string {
    return TIPO_LABELS[t] ?? t;
  }

  private carregarOpcoes(): void {
    const tipos: ContainerOpcaoTipo[] = ['embarques', 'navios', 'bls', 'produtos', 'clientes', 'portos'];
    let pendentes = tipos.length;
    let falhou = false;
    for (const tipo of tipos) {
      this.svc.opcoesRef(tipo).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: (l) => this.opcoes.update((o) => ({ ...o, [tipo]: l })),
        error: (e) => {
          if (!falhou) {
            falhou = true;
            this.erro.set(containerErrorMessage(e, 'Não foi possível carregar as listas de seleção.'));
          }
          this.opcoes.update((o) => ({ ...o, [tipo]: [] }));
          if (--pendentes === 0) this.carregandoOpcoes.set(false);
        },
        complete: () => {
          if (!falhou || pendentes > 0) {
            if (--pendentes === 0) this.carregandoOpcoes.set(false);
          }
        },
      });
    }
  }

  /** Ao selecionar o embarque, preenche e trava os campos que ele define; ao limpar, destrava. */
  private aoSelecionarEmbarque(id: string): void {
    if (!id) {
      for (const c of CAMPOS_DO_EMBARQUE) this.form.controls[c].enable({ emitEvent: false });
      return;
    }
    this.carregandoEmbarque.set(true);
    this.erro.set(null);
    this.embarques.getEmbarqueById(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (e) => {
        if (this.form.controls.shipmentId.value !== id) return;
        this.form.patchValue({
          vesselId: e.vesselId ?? '',
          bookingNumber: e.bookingNumber ?? '',
          shipperId: e.exporterId ?? '',
          consigneeId: e.importerId ?? '',
          commodityId: e.commodityId ?? '',
          originPortId: e.portOriginId ?? '',
          destinationPortId: e.portDestinationId ?? '',
        });
        if (e.billOfLadingId && !this.form.controls.billOfLadingId.value) {
          this.form.controls.billOfLadingId.setValue(e.billOfLadingId);
        }
        for (const c of CAMPOS_DO_EMBARQUE) this.form.controls[c].disable({ emitEvent: false });
        this.carregandoEmbarque.set(false);
      },
      error: (err) => {
        this.carregandoEmbarque.set(false);
        this.form.controls.shipmentId.setValue('', { emitEvent: false });
        this.erro.set(containerErrorMessage(err, 'Não foi possível carregar os dados do embarque.'));
      },
    });
  }

  private paraEntrada(): ContainerEntrada {
    const v = this.form.getRawValue();
    const opt = (s: string): string | undefined => (s.trim() ? s.trim() : undefined);
    const num = (n: number | null): number | undefined => (n === null || n === undefined ? undefined : Number(n));
    return {
      containerNumber: normalizeContainerNumber(v.containerNumber),
      size: v.size as ContainerSize,
      equipmentType: v.equipmentType as EquipmentType,
      shipmentId: opt(v.shipmentId),
      vesselId: v.vesselId,
      bookingNumber: v.bookingNumber.trim(),
      billOfLadingId: opt(v.billOfLadingId),
      commodityId: v.commodityId,
      shipperId: v.shipperId,
      consigneeId: v.consigneeId,
      grossWeight: num(v.grossWeight),
      sealNumber: opt(v.sealNumber),
      originPortId: opt(v.originPortId),
      destinationPortId: opt(v.destinationPortId),
      freeDays: Number(v.freeDays),
      demurrageDailyRate: Number(v.demurrageDailyRate),
      detentionDailyRate: num(v.detentionDailyRate),
      detentionFreeDays: num(v.detentionFreeDays),
    };
  }

  salvar(): void {
    if (this.salvando()) return;
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.salvando.set(true);
    this.erro.set(null);
    this.svc.criar(this.paraEntrada()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (c) => {
        this.salvando.set(false);
        this.dialogRef.close(c);
      },
      error: (e) => {
        this.salvando.set(false);
        this.erro.set(containerErrorMessage(e, 'Não foi possível cadastrar o container.'));
      },
    });
  }

  cancelar(): void {
    this.dialogRef.close();
  }
}
