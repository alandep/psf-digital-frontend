import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import {
  AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, ValidatorFn, Validators
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';

import {
  TransportadorasHttpService, somenteDigitos
} from '../../../../services/logistics/transportadoras-http.service';
import { RefOption } from '../../../../services/referencias/referencias.types';
import {
  CarrierStatus, ModalType, TransportadoraCadastrais, TransportadoraCadastroRequest
} from '../../../../../types/transportadoras';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { InputMaskDirective } from '../../../../shared/directives/input-mask.directive';
import { isValidCnpj, telefoneValidator } from '../../../../shared/validators/br-document.validators';

export interface TransportadoraFormDialogNovoData {
  /** Presente = edição (envia `version`). */
  transportadora?: TransportadoraCadastrais | null;
}

/** Vocabulário de modais do contrato. */
export const MODAIS_TRANSPORTADORA: ModalType[] = [
  'RODOVIÁRIO', 'FERROVIÁRIO', 'MARÍTIMO', 'FLUVIAL', 'AÉREO', 'MULTIMODAL'
];
export const STATUS_TRANSPORTADORA: CarrierStatus[] = ['ATIVA', 'INATIVA', 'SUSPENSA', 'HOMOLOGAÇÃO'];

export function cnpjValidoValidator(): ValidatorFn {
  return (c: AbstractControl): ValidationErrors | null => {
    const v = c.value as string | null;
    return !v || isValidCnpj(v) ? null : { cnpjInvalido: true };
  };
}

export function websiteValidator(): ValidatorFn {
  return (c: AbstractControl): ValidationErrors | null => {
    const v = ((c.value as string | null) ?? '').trim();
    if (!v) return null;
    try {
      const u = new URL(v);
      return u.protocol === 'http:' || u.protocol === 'https:' ? null : { website: true };
    } catch {
      return { website: true };
    }
  };
}

@Component({
  selector: 'app-transportadora-form-dialog-novo',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule,
    MatProgressBarModule, MatSnackBarModule, MatDialogModule, RefAutocompleteComponent, InputMaskDirective
  ],
  template: `
    <h2 mat-dialog-title>{{ editando ? 'Editar Transportadora' : 'Nova Transportadora' }}</h2>
    <mat-progress-bar *ngIf="salvando" mode="indeterminate"></mat-progress-bar>
    <form [formGroup]="form" (ngSubmit)="salvar()">
      <mat-dialog-content class="grade">
        <mat-form-field appearance="outline" class="col-2">
          <mat-label>Razão social</mat-label>
          <input matInput formControlName="razaoSocial" maxlength="200" required>
          <mat-error>Informe a razão social</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Nome fantasia</mat-label>
          <input matInput formControlName="nomeFantasia" maxlength="200">
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>CNPJ</mat-label>
          <input matInput formControlName="cnpj" appMask="cnpj" inputmode="numeric" required placeholder="00.000.000/0000-00">
          <mat-error>{{ form.controls.cnpj.hasError('duplicado') ? 'CNPJ já cadastrado' : form.controls.cnpj.hasError('cnpjInvalido') ? 'CNPJ inválido' : 'Informe o CNPJ' }}</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Modal principal</mat-label>
          <mat-select formControlName="modalPrincipal" required>
            <mat-option *ngFor="let m of modais" [value]="m">{{ m }}</mat-option>
          </mat-select>
          <mat-error>Informe o modal</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Status</mat-label>
          <mat-select formControlName="status" required>
            <mat-option *ngFor="let s of statuses" [value]="s">{{ s }}</mat-option>
          </mat-select>
        </mat-form-field>

        <app-ref-autocomplete label="País" formControlName="country" [options]="paises" [required]="true"
                              placeholder="Buscar país..."></app-ref-autocomplete>
        <ng-container *ngIf="brasil; else exterior">
          <mat-form-field appearance="outline">
            <mat-label>Estado</mat-label>
            <mat-select formControlName="state">
              <mat-option [value]="''">Não informado</mat-option>
              <mat-option *ngFor="let e of estados" [value]="e.value">{{ e.nome }} ({{ e.value }})</mat-option>
            </mat-select>
          </mat-form-field>
          <app-ref-autocomplete label="Cidade" formControlName="city" [options]="cidades"
                                placeholder="Buscar cidade..."></app-ref-autocomplete>
        </ng-container>
        <ng-template #exterior>
          <mat-form-field appearance="outline">
            <mat-label>Estado/Província</mat-label>
            <input matInput formControlName="state" maxlength="100">
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Cidade</mat-label>
            <input matInput formControlName="city" maxlength="100">
          </mat-form-field>
        </ng-template>

        <mat-form-field appearance="outline" class="col-2">
          <mat-label>Endereço</mat-label>
          <input matInput formControlName="address" maxlength="300">
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Contato comercial</mat-label>
          <input matInput formControlName="commercialContact" maxlength="150">
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Telefone</mat-label>
          <input matInput formControlName="phone" appMask="telefone" inputmode="tel" placeholder="(00) 00000-0000">
          <mat-error>Telefone inválido (DDD + número)</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>E-mail</mat-label>
          <input matInput type="email" formControlName="email" maxlength="200">
          <mat-error>E-mail inválido</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Website</mat-label>
          <input matInput formControlName="website" maxlength="200" placeholder="https://...">
          <mat-error>Informe uma URL iniciando com http:// ou https://</mat-error>
        </mat-form-field>
        <p class="erro" *ngIf="erro" role="alert">{{ erro }}</p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" (click)="cancelar()" [disabled]="salvando">Cancelar</button>
        <button mat-flat-button color="primary" type="submit" [disabled]="form.invalid || salvando">
          {{ editando ? 'Salvar' : 'Cadastrar' }}
        </button>
      </mat-dialog-actions>
    </form>
  `,
  styles: [`
    .grade { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: 0 16px; min-width: min(780px, 85vw); }
    .col-2 { grid-column: span 2; }
    @media (max-width: 600px) { .col-2 { grid-column: span 1; } }
    .erro { grid-column: 1 / -1; color: #b3261e; margin: 0; }
  `]
})
export class TransportadoraFormDialogNovoComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly svc = inject(TransportadorasHttpService);
  private readonly snack = inject(MatSnackBar);
  private readonly dialogRef = inject<MatDialogRef<TransportadoraFormDialogNovoComponent, TransportadoraCadastrais>>(MatDialogRef);
  private readonly data = inject<TransportadoraFormDialogNovoData | null>(MAT_DIALOG_DATA, { optional: true });

  readonly modais = MODAIS_TRANSPORTADORA;
  readonly statuses = STATUS_TRANSPORTADORA;
  readonly editando = !!this.data?.transportadora;

  paises: RefOption[] = [];
  estados: RefOption[] = [];
  cidades: RefOption[] = [];
  salvando = false;
  erro = '';

  readonly form = this.fb.nonNullable.group({
    razaoSocial: ['', [Validators.required, Validators.maxLength(200)]],
    nomeFantasia: [''],
    cnpj: ['', [Validators.required, cnpjValidoValidator()]],
    modalPrincipal: ['RODOVIÁRIO' as ModalType, Validators.required],
    country: ['Brasil', Validators.required],
    state: [''],
    city: [''],
    address: [''],
    commercialContact: [''],
    phone: ['', telefoneValidator()],
    email: ['', Validators.email],
    website: ['', websiteValidator()],
    status: ['ATIVA' as CarrierStatus, Validators.required]
  });

  get brasil(): boolean {
    return this.form.controls.country.value === 'Brasil';
  }

  ngOnInit(): void {
    const t = this.data?.transportadora;
    if (t) {
      this.form.patchValue({
        razaoSocial: t.razaoSocial, nomeFantasia: t.nomeFantasia ?? '', cnpj: t.cnpj,
        modalPrincipal: t.modalPrincipal, country: t.country, state: t.state ?? '', city: t.city ?? '',
        address: t.address ?? '', commercialContact: t.commercialContact ?? '', phone: t.phone ?? '',
        email: t.email ?? '', website: t.website ?? '', status: t.status
      });
    }
    this.svc.paises().subscribe({ next: (p) => (this.paises = p), error: () => (this.paises = []) });
    this.svc.estados().subscribe({
      next: (l) => {
        this.estados = l.map((e) => ({ value: e.uf, nome: e.name, codigo: e.uf }));
        this.carregarCidades(this.form.controls.state.value);
      },
      error: () => (this.estados = [])
    });
    this.form.controls.state.valueChanges.subscribe((uf) => {
      this.form.controls.city.setValue('', { emitEvent: false });
      this.carregarCidades(uf);
    });
    this.form.controls.country.valueChanges.subscribe(() => {
      this.form.patchValue({ state: '', city: '' }, { emitEvent: false });
      this.cidades = [];
    });
  }

  private carregarCidades(uf: string): void {
    if (!uf || !this.brasil) {
      this.cidades = [];
      return;
    }
    this.svc.cidades(uf).subscribe({
      next: (l) => (this.cidades = l.map((c) => ({ value: c.name, nome: c.name, codigo: c.uf }))),
      error: () => (this.cidades = [])
    });
  }

  cancelar(): void {
    this.dialogRef.close();
  }

  salvar(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const req: TransportadoraCadastroRequest = {
      razaoSocial: v.razaoSocial.trim(),
      nomeFantasia: v.nomeFantasia.trim() || undefined,
      cnpj: somenteDigitos(v.cnpj),
      modalPrincipal: v.modalPrincipal,
      country: v.country,
      state: v.state || undefined,
      city: v.city || undefined,
      address: v.address.trim() || undefined,
      commercialContact: v.commercialContact.trim() || undefined,
      phone: somenteDigitos(v.phone) || undefined,
      email: v.email.trim() || undefined,
      website: v.website.trim() || undefined,
      status: v.status
    };
    this.salvando = true;
    this.erro = '';
    const atual = this.data?.transportadora;
    const chamada = atual
      ? this.svc.atualizar(atual.id, { ...req, version: atual.version })
      : this.svc.criar(req);
    chamada.subscribe({
      next: (r) => {
        this.salvando = false;
        this.snack.open(atual ? 'Transportadora atualizada.' : 'Transportadora cadastrada.', 'OK', { duration: 4000 });
        this.dialogRef.close(r);
      },
      error: (e: Error & { status?: number }) => {
        this.salvando = false;
        if (e.status === 409 && !atual) {
          this.form.controls.cnpj.setErrors({ duplicado: true });
          this.erro = 'CNPJ já cadastrado.';
          this.snack.open('CNPJ já cadastrado.', 'OK', { duration: 6000 });
        } else if (e.status === 409) {
          this.erro = e.message || 'Conflito: o cadastro foi alterado por outro usuário. Reabra e tente novamente.';
          this.snack.open(this.erro, 'OK', { duration: 6000 });
        } else if (e.status === 422) {
          this.erro = e.message || 'Dados inválidos. Revise os campos.';
          this.snack.open(this.erro, 'OK', { duration: 6000 });
        } else {
          this.erro = e.message;
          this.snack.open(e.message, 'OK', { duration: 6000 });
        }
      }
    });
  }
}
