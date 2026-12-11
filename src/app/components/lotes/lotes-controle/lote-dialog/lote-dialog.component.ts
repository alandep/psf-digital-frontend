import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { forkJoin, of } from 'rxjs';
import { catchError } from 'rxjs/operators';

import { MatDialogModule, MatDialogRef, MAT_DIALOG_DATA } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTabsModule } from '@angular/material/tabs';
import { MatListModule } from '@angular/material/list';
import { MatDividerModule } from '@angular/material/divider';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';

import {
  Lote,
  LoteEntrada,
  LoteStatus,
  LOTE_STATUS_LABELS,
  AILotScore,
  Armazem,
  QualityInspection,
  StockMovement
} from '../../../../../types/lotes';
import { LotesHttpService } from '../../../../services/lotes/lotes-http.service';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { PT_BR_DATE_PROVIDERS } from '../../../../shared/date/pt-br-date-adapter';
import { parseIsoDate, toIsoDate } from '../../../../shared/date/date-utils';
import { aplicarErrosCampos } from '../../../../services/http-erro';

export interface LoteDialogData {
  lot: Lote | null;
  mode: 'view' | 'create' | 'edit';
  products: RefOption[];
  harvests: string[];
  warehouses: Armazem[];
  countries: RefOption[];
}

const ROTULOS: Record<string, string> = {
  productId: 'Produto',
  harvest: 'Safra',
  warehouseId: 'Armazém',
  quantity: 'Quantidade',
  unit: 'Unidade',
  expiryDate: 'Vencimento',
  destinationCountry: 'País de destino',
  humidity: 'Umidade',
  impurity: 'Impureza',
  protein: 'Proteína'
};

@Component({
  selector: 'app-lote-dialog',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatIconModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatTabsModule,
    MatListModule,
    MatDividerModule,
    MatProgressBarModule,
    MatDatepickerModule,
    MatTooltipModule,
    MatSlideToggleModule,
    MatSnackBarModule,
    RefAutocompleteComponent
  ],
  providers: [...PT_BR_DATE_PROVIDERS],
  templateUrl: './lote-dialog.component.html',
  styleUrls: ['./lote-dialog.component.scss']
})
export class LoteDialogComponent implements OnInit {
  private dialogRef = inject(MatDialogRef<LoteDialogComponent>);
  public data: LoteDialogData = inject(MAT_DIALOG_DATA);
  private formBuilder = inject(FormBuilder);
  private lotes = inject(LotesHttpService);
  private snackBar = inject(MatSnackBar);

  readonly unidades = ['KG', 'MT', 'TON', 'SACAS'];
  readonly statusLabels = LOTE_STATUS_LABELS;

  createForm!: FormGroup;
  qualityForm!: FormGroup;
  armazemForm!: FormGroup;
  novoArmazem = false;
  salvando = false;
  erro: string | null = null;

  warehouses: Armazem[] = [];
  qualityInspections: QualityInspection[] = [];
  movementHistory: StockMovement[] = [];
  aiInsights: AILotScore | null = null;
  carregandoDetalhe = false;

  constructor() {
    this.warehouses = (this.data.warehouses ?? []).filter((w) => w.ativo);
    this.initializeForms();
    if (this.data.mode === 'edit' && this.data.lot) {
      this.populateEditForm(this.data.lot);
    }
  }

  ngOnInit(): void {
    if (this.data.mode === 'view' && this.data.lot) {
      this.carregarDetalhe(this.data.lot.id);
    }
  }

  private carregarDetalhe(id: string): void {
    this.carregandoDetalhe = true;
    forkJoin({
      ins: this.lotes.getQualityInspections(id).pipe(catchError(() => of([] as QualityInspection[]))),
      mov: this.lotes.getMovementHistory(id).pipe(catchError(() => of([] as StockMovement[]))),
      ia: this.lotes.getAIInsights(id).pipe(catchError(() => of(null)))
    }).subscribe((r) => {
      this.qualityInspections = r.ins;
      this.movementHistory = r.mov;
      this.aiInsights = r.ia;
      this.carregandoDetalhe = false;
    });
  }

  private initializeForms(): void {
    this.createForm = this.formBuilder.group({
      productId: ['', Validators.required],
      harvest: ['', Validators.required],
      warehouseId: ['', Validators.required],
      quantity: [null, [Validators.required, Validators.min(0.001)]],
      unit: ['KG', Validators.required],
      expiryDate: [null as Date | null, Validators.required],
      destinationCountry: [''],
      section: [''],
      row: [''],
      position: [''],
      farmName: [''],
      farmPlot: [''],
      producerName: [''],
      productionDate: [null as Date | null]
    });

    this.qualityForm = this.formBuilder.group({
      humidity: [null, [Validators.min(0), Validators.max(100)]],
      impurity: [null, [Validators.min(0), Validators.max(100)]],
      protein: [null, [Validators.min(0), Validators.max(100)]],
      pH: [null, [Validators.min(0), Validators.max(14)]],
      weight: [null, [Validators.min(0)]],
      temperature: [null, [Validators.min(-40), Validators.max(60)]],
      color: [''],
      odor: [''],
      pestPresence: [false],
      labResults: [''],
      inspectedBy: ['', Validators.required],
      inspectedAt: [new Date() as Date | null, Validators.required]
    });

    this.armazemForm = this.formBuilder.group({
      nome: ['', [Validators.required, Validators.minLength(2)]],
      cidade: [''],
      uf: ['', [Validators.pattern(/^[A-Za-z]{2}$/)]],
      capacidadeT: [null, [Validators.min(0)]]
    });
  }

  private populateEditForm(lot: Lote): void {
    this.createForm.patchValue({
      productId: lot.productId,
      harvest: lot.harvest,
      warehouseId: lot.warehouseId,
      quantity: lot.quantity,
      unit: lot.unit || 'KG',
      expiryDate: parseIsoDate(lot.expiryDate),
      destinationCountry: lot.destinationCountry ?? '',
      section: lot.physicalLocation?.section ?? '',
      row: lot.physicalLocation?.row ?? '',
      position: lot.physicalLocation?.position ?? '',
      farmName: lot.farmName ?? '',
      farmPlot: lot.farmPlot ?? '',
      producerName: lot.producerName ?? '',
      productionDate: parseIsoDate(lot.productionDate)
    });
    if (lot.warehouseId && !this.warehouses.some((w) => w.id === lot.warehouseId)) {
      this.warehouses = [
        ...this.warehouses,
        { id: lot.warehouseId, nome: lot.warehouseName, cidade: null, uf: null, capacidadeT: null, ativo: false }
      ];
    }
  }

  close(): void {
    this.dialogRef.close(null);
  }

  /** Grava o lote no backend; a lista é recarregada pelo componente pai. */
  saveLot(): void {
    if (this.createForm.invalid) {
      this.createForm.markAllAsTouched();
      return;
    }
    const f = this.createForm.getRawValue();
    const temLocal = !!(f.section || f.row || f.position);
    const entrada: LoteEntrada = {
      productId: f.productId,
      harvest: f.harvest,
      warehouseId: f.warehouseId,
      quantity: Number(f.quantity),
      unit: f.unit,
      expiryDate: toIsoDate(f.expiryDate),
      physicalLocation: temLocal
        ? { warehouseId: f.warehouseId, section: f.section, row: f.row, position: f.position }
        : null,
      destinationCountry: f.destinationCountry || null,
      farmName: f.farmName || null,
      farmPlot: f.farmPlot || null,
      producerName: f.producerName || null,
      productionDate: toIsoDate(f.productionDate)
    };
    this.salvando = true;
    this.erro = null;
    const req =
      this.data.mode === 'create' || !this.data.lot
        ? this.lotes.createLote(entrada)
        : this.lotes.updateLote(this.data.lot.id, entrada);
    req.subscribe({
      next: (l) => {
        this.salvando = false;
        this.dialogRef.close({ action: this.data.mode === 'create' ? 'created' : 'updated', lote: l });
      },
      error: (e: Error) => {
        this.salvando = false;
        const msgs = aplicarErrosCampos(this.createForm, e, ROTULOS);
        this.erro = msgs.length ? msgs.join(' · ') : e.message;
      }
    });
  }

  criarArmazem(): void {
    if (this.armazemForm.invalid) {
      this.armazemForm.markAllAsTouched();
      return;
    }
    const a = this.armazemForm.getRawValue();
    this.lotes
      .criarArmazem(a.nome, a.cidade || null, a.uf ? String(a.uf).toUpperCase() : null, a.capacidadeT ?? null)
      .subscribe({
        next: (w) => {
          this.warehouses = [...this.warehouses, w];
          this.createForm.patchValue({ warehouseId: w.id });
          this.novoArmazem = false;
          this.armazemForm.reset();
        },
        error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
      });
  }

  saveQualityInspection(): void {
    if (this.qualityForm.invalid || !this.data.lot) {
      this.qualityForm.markAllAsTouched();
      return;
    }
    const v = this.qualityForm.getRawValue();
    const num = (x: unknown) => (x === null || x === '' || x === undefined ? null : Number(x));
    this.lotes
      .saveQualityInspection(this.data.lot.id, {
        humidity: num(v.humidity),
        impurity: num(v.impurity),
        protein: num(v.protein),
        pH: num(v.pH),
        weight: num(v.weight),
        temperature: num(v.temperature),
        color: v.color || null,
        odor: v.odor || null,
        pestPresence: !!v.pestPresence,
        labResults: v.labResults || null,
        inspectedBy: v.inspectedBy || null,
        inspectedAt: v.inspectedAt ? new Date(v.inspectedAt).toISOString() : null
      })
      .subscribe({
        next: () => {
          this.snackBar.open('Inspeção registrada. Score do lote recalculado.', 'Fechar', { duration: 3000 });
          this.qualityForm.reset({ pestPresence: false, inspectedAt: new Date() });
          this.carregarDetalhe(this.data.lot!.id);
        },
        error: (e: Error) => {
          const msgs = aplicarErrosCampos(this.qualityForm, e, ROTULOS);
          this.snackBar.open(msgs.length ? msgs.join(' · ') : e.message, 'Fechar', { duration: 6000 });
        }
      });
  }

  formatDate(date: Date | string | null | undefined): string {
    if (!date) return '-';
    const d = typeof date === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(date) ? new Date(date + 'T00:00:00') : new Date(date);
    return d.toLocaleDateString('pt-BR');
  }

  formatQuantity(value: number | undefined | null, unit?: string): string {
    if (value === undefined || value === null) return '-';
    return new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 3 }).format(value) + ' ' + (unit || this.data.lot?.unit || 'kg');
  }

  nomeStatus(s: LoteStatus | null | undefined): string {
    return s ? LOTE_STATUS_LABELS[s] ?? s : '-';
  }

  getStatusColor(status: LoteStatus): string {
    switch (status) {
      case 'DISPONIVEL': return 'green';
      case 'BLOQUEADO': return 'red';
      case 'QUARENTENA': return 'orange';
      case 'EM_TRANSITO': return 'blue';
      case 'RESERVADO': return 'purple';
      default: return 'grey';
    }
  }

  getScoreColor(score: number): string {
    if (score >= 80) return 'green';
    if (score >= 50) return 'yellow';
    return 'red';
  }

  getSeverityColor(severity: string): string {
    switch (severity) {
      case 'CRITICAL': return 'red';
      case 'HIGH': return 'orange';
      case 'MEDIUM': return 'yellow';
      case 'LOW': return 'green';
      default: return 'grey';
    }
  }

  getMovementIcon(movementType: string): string {
    switch (movementType) {
      case 'ENTRY': return 'login';
      case 'BLOCK': return 'block';
      case 'UNBLOCK': return 'lock_open';
      case 'RESERVE': return 'bookmark';
      case 'EXPORT': return 'flight_takeoff';
      case 'TRANSFER': return 'swap_horiz';
      default: return 'sync';
    }
  }

  nomeMovimento(t: string): string {
    const m: Record<string, string> = {
      ENTRY: 'Entrada',
      BLOCK: 'Bloqueio',
      UNBLOCK: 'Desbloqueio',
      RESERVE: 'Reserva',
      EXPORT: 'Exportação',
      TRANSFER: 'Alteração',
      STATUS_CHANGE: 'Mudança de status'
    };
    return m[t] ?? t;
  }

  getDialogTitle(): string {
    if (this.data.mode === 'create') return 'Novo Lote';
    if (this.data.mode === 'edit' && this.data.lot) return `Editar ${this.data.lot.loteNumber}`;
    return this.data.lot?.loteNumber ?? 'Lote';
  }

  getDialogIcon(): string {
    if (this.data.mode === 'create') return 'add_circle';
    if (this.data.mode === 'edit') return 'edit';
    return 'inventory_2';
  }
}
