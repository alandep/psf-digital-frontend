import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatChipInputEvent, MatChipsModule } from '@angular/material/chips';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { PortosHttpService, portoErrorMessage } from '../../../../services/logistics/portos-http.service';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import {
  OperationalStatus,
  PortType,
  PortoCadastroRequest,
  PortoDetalhe,
  PortoInfraestrutura,
} from '../../../../../types/portos';

export interface PortoFormDialogData {
  /** Presente na edição; ausente em "Novo Porto". */
  porto?: PortoDetalhe;
}

/** Vocabulários do contrato (docs/portos-contract.md). */
export const PORT_TYPES: PortType[] = ['MARÍTIMO', 'FLUVIAL', 'AÉREO', 'FERROVIÁRIO', 'MULTIMODAL'];
export const OPERATIONAL_STATUSES: OperationalStatus[] = [
  'OPERACIONAL', 'PARCIAL', 'CONGESTIONADO', 'INOPERANTE', 'MANUTENÇÃO',
];

const UFS = [
  'AC', 'AL', 'AP', 'AM', 'BA', 'CE', 'DF', 'ES', 'GO', 'MA', 'MT', 'MS', 'MG', 'PA', 'PB', 'PR', 'PE', 'PI',
  'RJ', 'RN', 'RS', 'RO', 'RR', 'SC', 'SP', 'SE', 'TO',
];

/** Campos do formulário que recebem erros de campo do backend. */
const FIELD_ALIASES: Record<string, string> = {
  portoReferenciaId: 'portoReferenciaId',
  latitude: 'latitude',
  longitude: 'longitude',
  city: 'city',
  portType: 'portType',
  operationalStatus: 'operationalStatus',
  operator: 'operator',
  annualCapacity: 'annualCapacity',
  operatingHours: 'operatingHours',
};

const numOrNull = (v: number | string | null | undefined): number | null => {
  if (v === null || v === undefined || v === '') return null;
  const n = Number(v);
  return Number.isFinite(n) ? n : null;
};

const nonNeg = [Validators.min(0)];

@Component({
  selector: 'app-porto-form-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    ReactiveFormsModule, MatDialogModule, MatFormFieldModule, MatInputModule, MatSelectModule, MatButtonModule,
    MatIconModule, MatChipsModule, MatProgressBarModule, MatSnackBarModule, RefAutocompleteComponent,
  ],
  template: `
    <h2 mat-dialog-title>{{ editando ? 'Editar Porto' : 'Novo Porto' }}</h2>
    <form [formGroup]="form" (ngSubmit)="salvar()" novalidate>
      <mat-dialog-content class="content">
        @if (saving()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
        @if (erroGeral()) { <div class="error" role="alert">{{ erroGeral() }}</div> }

        <h3>Dados gerais</h3>
        <div class="grid">
          <app-ref-autocomplete label="Porto de referência" formControlName="portoReferenciaId"
                                [options]="portosRef()" [loading]="carregandoRefs()" [required]="true"
                                placeholder="Buscar porto de referência..."></app-ref-autocomplete>
          <mat-form-field appearance="outline">
            <mat-label>Nome</mat-label>
            <input matInput [value]="nome()" readonly>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>UN/LOCODE</mat-label>
            <input matInput [value]="unLocode()" readonly>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>País</mat-label>
            <input matInput [value]="pais()" readonly>
          </mat-form-field>

          @if (brasil()) {
            <mat-form-field appearance="outline">
              <mat-label>UF</mat-label>
              <mat-select [value]="uf()" (selectionChange)="onUf($event.value)">
                <mat-option [value]="''">Selecione</mat-option>
                @for (u of ufs; track u) { <mat-option [value]="u">{{ u }}</mat-option> }
              </mat-select>
            </mat-form-field>
            <app-ref-autocomplete label="Cidade" formControlName="city" [options]="cidades()"
                                  [loading]="carregandoCidades()" placeholder="Buscar cidade..."></app-ref-autocomplete>
          } @else {
            <mat-form-field appearance="outline">
              <mat-label>Cidade</mat-label>
              <input matInput formControlName="city" maxlength="120">
              @if (form.controls.city.hasError('server')) { <mat-error>{{ form.controls.city.getError('server') }}</mat-error> }
            </mat-form-field>
          }

          <mat-form-field appearance="outline">
            <mat-label>Latitude</mat-label>
            <input matInput type="number" step="any" formControlName="latitude" inputmode="decimal">
            @if (form.controls.latitude.hasError('min') || form.controls.latitude.hasError('max')) {
              <mat-error>Latitude deve estar entre -90 e 90</mat-error>
            } @else if (form.controls.latitude.hasError('server')) {
              <mat-error>{{ form.controls.latitude.getError('server') }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Longitude</mat-label>
            <input matInput type="number" step="any" formControlName="longitude" inputmode="decimal">
            @if (form.controls.longitude.hasError('min') || form.controls.longitude.hasError('max')) {
              <mat-error>Longitude deve estar entre -180 e 180</mat-error>
            } @else if (form.controls.longitude.hasError('server')) {
              <mat-error>{{ form.controls.longitude.getError('server') }}</mat-error>
            }
          </mat-form-field>

          <mat-form-field appearance="outline">
            <mat-label>Tipo</mat-label>
            <mat-select formControlName="portType" required>
              @for (t of tipos; track t) { <mat-option [value]="t">{{ t }}</mat-option> }
            </mat-select>
            <mat-error>Informe o tipo</mat-error>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Status operacional</mat-label>
            <mat-select formControlName="operationalStatus" required>
              @for (s of statuses; track s) { <mat-option [value]="s">{{ s }}</mat-option> }
            </mat-select>
            <mat-error>Informe o status operacional</mat-error>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Operador</mat-label>
            <input matInput formControlName="operator" maxlength="160">
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Capacidade anual</mat-label>
            <input matInput type="number" min="0" formControlName="annualCapacity">
            @if (form.controls.annualCapacity.hasError('min')) { <mat-error>Não pode ser negativa</mat-error> }
            @else if (form.controls.annualCapacity.hasError('server')) { <mat-error>{{ form.controls.annualCapacity.getError('server') }}</mat-error> }
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Horário de operação</mat-label>
            <input matInput formControlName="operatingHours" maxlength="120" placeholder="Ex.: 24h ou 06:00-22:00">
          </mat-form-field>
        </div>

        <h3>Infraestrutura</h3>
        <div class="grid" formGroupName="infra">
          <mat-form-field appearance="outline"><mat-label>Berços</mat-label>
            <input matInput type="number" min="0" step="1" formControlName="berthCount"></mat-form-field>
          <mat-form-field appearance="outline"><mat-label>Calado máximo (m)</mat-label>
            <input matInput type="number" min="0" step="any" formControlName="maxDraft"></mat-form-field>
          <mat-form-field appearance="outline"><mat-label>Capacidade de armazenagem</mat-label>
            <input matInput type="number" min="0" step="any" formControlName="storageCapacity"></mat-form-field>
          <mat-form-field appearance="outline"><mat-label>Silos</mat-label>
            <input matInput type="number" min="0" step="1" formControlName="siloCount"></mat-form-field>
          <mat-form-field appearance="outline"><mat-label>Armazéns</mat-label>
            <input matInput type="number" min="0" step="1" formControlName="warehouseCount"></mat-form-field>
          <mat-form-field appearance="outline"><mat-label>Pátio de contêineres</mat-label>
            <input matInput type="number" min="0" step="any" formControlName="containerYardCapacity"></mat-form-field>
          <mat-form-field appearance="outline"><mat-label>Capacidade de movimentação diária</mat-label>
            <input matInput type="number" min="0" step="any" formControlName="dailyMovementCapacity"></mat-form-field>
          <mat-form-field appearance="outline"><mat-label>Modais suportados</mat-label>
            <mat-select formControlName="supportedModals" multiple>
              @for (t of tipos; track t) { <mat-option [value]="t">{{ t }}</mat-option> }
            </mat-select>
          </mat-form-field>
        </div>

        <mat-form-field appearance="outline" class="full">
          <mat-label>Equipamentos</mat-label>
          <mat-chip-grid #gridEq aria-label="Equipamentos">
            @for (e of equipamentos(); track e) {
              <mat-chip-row (removed)="remover('equipment', e)">{{ e }}
                <button matChipRemove type="button" [attr.aria-label]="'Remover ' + e"><mat-icon>cancel</mat-icon></button>
              </mat-chip-row>
            }
          </mat-chip-grid>
          <input placeholder="Digite e pressione Enter" [matChipInputFor]="gridEq"
                 [matChipInputAddOnBlur]="true" (matChipInputTokenEnd)="adicionar('equipment', $event)">
        </mat-form-field>

        <mat-form-field appearance="outline" class="full">
          <mat-label>Serviços aduaneiros</mat-label>
          <mat-chip-grid #gridSv aria-label="Serviços aduaneiros">
            @for (e of servicos(); track e) {
              <mat-chip-row (removed)="remover('customsServices', e)">{{ e }}
                <button matChipRemove type="button" [attr.aria-label]="'Remover ' + e"><mat-icon>cancel</mat-icon></button>
              </mat-chip-row>
            }
          </mat-chip-grid>
          <input placeholder="Digite e pressione Enter" [matChipInputFor]="gridSv"
                 [matChipInputAddOnBlur]="true" (matChipInputTokenEnd)="adicionar('customsServices', $event)">
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" [disabled]="saving()" (click)="ref.close()">Cancelar</button>
        <button mat-flat-button color="primary" type="submit" [disabled]="saving()">Salvar</button>
      </mat-dialog-actions>
    </form>
  `,
  styles: [`
    .content { min-width: min(880px, 90vw); }
    .grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 0 16px; }
    @media (max-width: 900px) { .grid { grid-template-columns: repeat(2, 1fr); } }
    @media (max-width: 600px) { .grid { grid-template-columns: 1fr; } }
    .full { width: 100%; }
    h3 { margin: 8px 0 12px; font-size: 15px; }
    .error { background: #fef2f2; color: #991b1b; padding: 8px 12px; border-radius: 6px; margin-bottom: 12px; }
  `],
})
export class PortoFormDialogComponent implements OnInit {
  readonly data = inject<PortoFormDialogData | null>(MAT_DIALOG_DATA, { optional: true });
  readonly ref = inject<MatDialogRef<PortoFormDialogComponent, PortoDetalhe>>(MatDialogRef);
  private readonly svc = inject(PortosHttpService);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  readonly tipos = PORT_TYPES;
  readonly statuses = OPERATIONAL_STATUSES;
  readonly ufs = UFS;
  readonly editando = !!this.data?.porto;

  readonly portosRef = signal<RefOption[]>([]);
  readonly paises = signal<RefOption[]>([]);
  readonly cidades = signal<RefOption[]>([]);
  readonly carregandoRefs = signal(false);
  readonly carregandoCidades = signal(false);
  readonly saving = signal(false);
  readonly erroGeral = signal<string | null>(null);

  readonly nome = signal('');
  readonly unLocode = signal('');
  readonly pais = signal('');
  readonly brasil = signal(false);
  readonly uf = signal('');
  readonly equipamentos = signal<string[]>([]);
  readonly servicos = signal<string[]>([]);

  readonly form = new FormGroup({
    portoReferenciaId: new FormControl<string>('', { nonNullable: true, validators: [Validators.required] }),
    city: new FormControl<string>('', { nonNullable: true }),
    latitude: new FormControl<number | null>(null, [Validators.min(-90), Validators.max(90)]),
    longitude: new FormControl<number | null>(null, [Validators.min(-180), Validators.max(180)]),
    portType: new FormControl<PortType | null>(null, [Validators.required]),
    operationalStatus: new FormControl<OperationalStatus | null>(null, [Validators.required]),
    operator: new FormControl<string>('', { nonNullable: true }),
    annualCapacity: new FormControl<number | null>(null, nonNeg),
    operatingHours: new FormControl<string>('', { nonNullable: true }),
    infra: new FormGroup({
      berthCount: new FormControl<number | null>(null, nonNeg),
      maxDraft: new FormControl<number | null>(null, nonNeg),
      storageCapacity: new FormControl<number | null>(null, nonNeg),
      siloCount: new FormControl<number | null>(null, nonNeg),
      warehouseCount: new FormControl<number | null>(null, nonNeg),
      containerYardCapacity: new FormControl<number | null>(null, nonNeg),
      dailyMovementCapacity: new FormControl<number | null>(null, nonNeg),
      supportedModals: new FormControl<string[]>([], { nonNullable: true }),
    }),
  });

  ngOnInit(): void {
    this.carregandoRefs.set(true);
    this.svc.portosReferencia().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.portosRef.set(l); this.carregandoRefs.set(false); this.atualizarSelecionado(); },
      error: (e) => { this.carregandoRefs.set(false); this.snack.open(portoErrorMessage(e, 'Não foi possível carregar os portos de referência.'), 'Fechar', { duration: 6000 }); },
    });
    this.svc.paises().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.paises.set(l); this.atualizarSelecionado(); },
      error: () => { /* o país segue o que o cadastro já tem */ },
    });

    this.form.controls.portoReferenciaId.valueChanges.pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.atualizarSelecionado());

    const p = this.data?.porto;
    if (p) {
      const g = p.dadosGerais;
      const i = p.infraestrutura;
      this.form.patchValue({
        portoReferenciaId: g.portoReferenciaId ?? g.unLocode,
        city: g.city ?? '',
        latitude: g.latitude,
        longitude: g.longitude,
        portType: g.portType,
        operationalStatus: g.operationalStatus,
        operator: g.operator ?? '',
        annualCapacity: g.annualCapacity,
        operatingHours: g.operatingHours ?? '',
        infra: {
          berthCount: i.berthCount, maxDraft: i.maxDraft, storageCapacity: i.storageCapacity,
          siloCount: i.siloCount, warehouseCount: i.warehouseCount, containerYardCapacity: i.containerYardCapacity,
          dailyMovementCapacity: i.dailyMovementCapacity, supportedModals: i.supportedModals ?? [],
        },
      });
      this.equipamentos.set([...(i.equipment ?? [])]);
      this.servicos.set([...(i.customsServices ?? [])]);
      this.nome.set(g.name);
      this.unLocode.set(g.unLocode);
      this.pais.set(g.country);
      this.brasil.set(this.ehBrasil(g.country, g.unLocode));
      // O porto de referência não muda na edição (nome, UN/LOCODE e país vêm dele).
      this.form.controls.portoReferenciaId.disable({ emitEvent: false });
    }
  }

  private ehBrasil(pais: string, code: string): boolean {
    const n = (pais ?? '').trim().toLowerCase();
    return n === 'brasil' || n === 'brazil' || (code ?? '').toUpperCase().startsWith('BR');
  }

  /** Preenche nome, UN/LOCODE e país (somente leitura) a partir do porto de referência escolhido. */
  private atualizarSelecionado(): void {
    if (this.editando) return;
    const id = this.form.controls.portoReferenciaId.value;
    const opt = this.portosRef().find((o) => o.value === id);
    if (!opt) {
      this.nome.set(''); this.unLocode.set(''); this.pais.set(''); this.brasil.set(false);
      this.uf.set(''); this.cidades.set([]);
      return;
    }
    const code = (opt.codigo ?? opt.value).toUpperCase();
    const a2 = code.slice(0, 2);
    const pais = this.paises().find((p) => (p.codigo ?? '').toUpperCase() === a2);
    this.nome.set(opt.nome);
    this.unLocode.set(code);
    this.pais.set(pais?.nome ?? a2);
    const br = a2 === 'BR';
    if (br !== this.brasil()) {
      this.form.controls.city.setValue('');
      this.uf.set('');
      this.cidades.set([]);
    }
    this.brasil.set(br);
  }

  onUf(uf: string): void {
    this.uf.set(uf);
    this.form.controls.city.setValue('');
    this.cidades.set([]);
    if (!uf) return;
    this.carregandoCidades.set(true);
    this.svc.cidades(uf).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.cidades.set(l); this.carregandoCidades.set(false); },
      error: (e) => {
        this.carregandoCidades.set(false);
        this.snack.open(portoErrorMessage(e, 'Não foi possível carregar as cidades.'), 'Fechar', { duration: 6000 });
      },
    });
  }

  adicionar(campo: 'equipment' | 'customsServices', ev: MatChipInputEvent): void {
    const v = (ev.value ?? '').trim();
    if (v) {
      const sig = campo === 'equipment' ? this.equipamentos : this.servicos;
      if (!sig().some((x) => x.toLowerCase() === v.toLowerCase())) sig.update((l) => [...l, v]);
    }
    ev.chipInput?.clear();
  }

  remover(campo: 'equipment' | 'customsServices', valor: string): void {
    (campo === 'equipment' ? this.equipamentos : this.servicos).update((l) => l.filter((x) => x !== valor));
  }

  private montar(): PortoCadastroRequest {
    const v = this.form.getRawValue();
    const i = v.infra;
    const infra: PortoInfraestrutura = {
      berthCount: numOrNull(i.berthCount),
      maxDraft: numOrNull(i.maxDraft),
      storageCapacity: numOrNull(i.storageCapacity),
      siloCount: numOrNull(i.siloCount),
      warehouseCount: numOrNull(i.warehouseCount),
      containerYardCapacity: numOrNull(i.containerYardCapacity),
      equipment: this.equipamentos(),
      dailyMovementCapacity: numOrNull(i.dailyMovementCapacity),
      supportedModals: i.supportedModals ?? [],
      customsServices: this.servicos(),
    };
    const req: PortoCadastroRequest = {
      portoReferenciaId: v.portoReferenciaId,
      country: this.pais() || undefined,
      city: v.city?.trim() || undefined,
      latitude: numOrNull(v.latitude),
      longitude: numOrNull(v.longitude),
      portType: v.portType as PortType,
      operator: v.operator?.trim() || undefined,
      annualCapacity: numOrNull(v.annualCapacity),
      operationalStatus: v.operationalStatus as OperationalStatus,
      operatingHours: v.operatingHours?.trim() || undefined,
      infraestrutura: infra,
    };
    if (this.editando) req.version = this.data?.porto?.dadosGerais.version ?? null;
    return req;
  }

  salvar(): void {
    this.erroGeral.set(null);
    this.form.markAllAsTouched();
    if (this.form.invalid || this.saving()) return;
    this.saving.set(true);
    const req = this.montar();
    const obs = this.editando
      ? this.svc.atualizar(this.data!.porto!.dadosGerais.id, req)
      : this.svc.criar(req);
    obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (porto) => {
        this.saving.set(false);
        this.snack.open(this.editando ? 'Porto atualizado.' : 'Porto cadastrado.', 'Fechar', { duration: 4000 });
        this.ref.close(porto);
      },
      error: (e) => { this.saving.set(false); this.tratarErro(e); },
    });
  }

  /** 422: marca os campos citados pelo backend; 409: porto duplicado ou versão divergente. */
  private tratarErro(e: unknown): void {
    const err = e as { status?: number; message?: string; errors?: unknown } | null;
    const msg = portoErrorMessage(e);
    if (err?.status === 422) {
      const lista = Array.isArray(err.errors) ? (err.errors as { field?: string; message?: string }[]) : [];
      let marcou = false;
      for (const it of lista) {
        const campo = it.field ? FIELD_ALIASES[it.field] : undefined;
        const ctrl = campo ? this.form.get(campo) : null;
        if (ctrl) {
          ctrl.setErrors({ ...(ctrl.errors ?? {}), server: it.message ?? 'Valor inválido' });
          ctrl.markAsTouched();
          marcou = true;
        }
      }
      if (!marcou) {
        const lower = (err.message ?? '').toLowerCase();
        const campo = ['latitude', 'longitude'].find((c) => lower.includes(c));
        const ctrl = campo ? this.form.get(campo) : null;
        if (ctrl) {
          ctrl.setErrors({ ...(ctrl.errors ?? {}), server: err.message });
          ctrl.markAsTouched();
          marcou = true;
        }
      }
      this.erroGeral.set(marcou ? 'Corrija os campos destacados.' : msg);
      this.snack.open(marcou ? 'Há campos inválidos no formulário.' : msg, 'Fechar', { duration: 6000 });
    } else if (err?.status === 409) {
      const versao = /vers[aã]o|version|alterad|diverg/i.test(err.message ?? '');
      this.erroGeral.set(versao
        ? 'Este porto foi alterado por outro usuário. Feche, reabra o registro e tente novamente.'
        : (err.message ?? 'Porto já cadastrado.'));
      this.snack.open(this.erroGeral()!, 'Fechar', { duration: 7000 });
    } else {
      this.erroGeral.set(msg);
      this.snack.open(msg, 'Fechar', { duration: 6000 });
    }
  }
}
