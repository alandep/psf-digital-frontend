import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { RefOption } from '../../../services/referencias/referencias.types';
import { ReferenciasHttpService } from '../../../services/referencias/referencias-http.service';
import { aplicarErrosCampos } from '../../../services/http-erro';
import { CATEGORIAS_LINK, InstitucionalHttpService, LinkOficial } from '../../../services/super-admin/institucional-http.service';

const ROTULOS: Record<string, string> = { categoria: 'Categoria', nome: 'Nome', url: 'URL', pais: 'País', descricao: 'Descrição' };

/** Link oficial: categoria e país em combos (países do cadastro de referências do EIP + Internacional). */
@Component({
  selector: 'app-link-dialog',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule,
    MatIconModule, MatProgressBarModule, RefAutocompleteComponent],
  template: `
    <h2 mat-dialog-title>{{ data ? 'Editar link oficial' : 'Novo link oficial' }}</h2>
    @if (salvando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      <form [formGroup]="form" class="grid">
        <mat-form-field appearance="outline"><mat-label>Categoria</mat-label>
          <mat-select formControlName="categoria" required>
            @for (c of categorias; track c[0]) { <mat-option [value]="c[0]">{{ c[1] }}</mat-option> }
          </mat-select></mat-form-field>
        <app-ref-autocomplete label="País" formControlName="pais" [options]="paises()" [loading]="carregandoPaises()"></app-ref-autocomplete>
        <mat-form-field appearance="outline" class="full"><mat-label>Nome</mat-label>
          <input matInput formControlName="nome" maxlength="160" required><mat-error>{{ msg('nome', 'Informe o nome') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline" class="full"><mat-label>URL</mat-label>
          <input matInput formControlName="url" maxlength="500" placeholder="https://" required>
          <mat-error>{{ msg('url', 'Use uma URL https:// completa') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline" class="full"><mat-label>Descrição</mat-label>
          <input matInput formControlName="descricao" maxlength="300"></mat-form-field>
      </form>
      @if (erros().length) { <div class="erro"><mat-icon>error_outline</mat-icon> {{ erros().join(' • ') }}</div> }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close [disabled]="salvando()">Cancelar</button>
      <button mat-raised-button color="primary" (click)="salvar()" [disabled]="salvando() || form.invalid">Salvar</button>
    </mat-dialog-actions>
  `,
  styles: [`.grid { display: grid; grid-template-columns: 1fr 1fr; gap: 0 12px; margin-top: 8px; } .full { grid-column: 1 / -1; }
    mat-dialog-content { min-width: min(600px, 92vw); } .erro { display: flex; gap: 6px; align-items: center; color: #c62828; font-size: 13px; }`]
})
export class LinkDialogComponent implements OnInit {
  data = inject<LinkOficial | null>(MAT_DIALOG_DATA);
  private ref = inject(MatDialogRef<LinkDialogComponent>);
  private http = inject(InstitucionalHttpService);
  private refs = inject(ReferenciasHttpService);
  private fb = inject(FormBuilder);
  readonly categorias = Object.entries(CATEGORIAS_LINK);
  readonly paises = signal<RefOption[]>([{ value: 'Internacional', nome: 'Internacional' }]);
  readonly carregandoPaises = signal(true);
  readonly salvando = signal(false);
  readonly erros = signal<string[]>([]);
  form = this.fb.group({
    categoria: [this.data?.categoria ?? 'BRAZIL', Validators.required],
    pais: [this.data?.pais ?? 'Brasil'],
    nome: [this.data?.nome ?? '', Validators.required],
    url: [this.data?.url ?? 'https://', [Validators.required, Validators.pattern(/^https:\/\/.+\..+/i)]],
    descricao: [this.data?.descricao ?? '']
  });

  ngOnInit(): void {
    this.refs.paises().subscribe({
      next: (l) => {
        const nomes = l.map((p) => ({ value: p.nome, nome: p.nome, codigo: p.codigo }));
        this.paises.set([{ value: 'Internacional', nome: 'Internacional' }, ...nomes]);
        this.carregandoPaises.set(false);
      },
      error: () => { this.paises.set([{ value: 'Internacional', nome: 'Internacional' }, { value: 'Brasil', nome: 'Brasil' }]); this.carregandoPaises.set(false); }
    });
  }

  msg(campo: string, padrao: string): string {
    return (this.form.get(campo)?.getError('servidor') as string) ?? padrao;
  }

  salvar(): void {
    this.salvando.set(true);
    this.erros.set([]);
    const v = this.form.getRawValue();
    this.http.salvarLink(this.data?.id ?? null, { categoria: v.categoria ?? 'OTHER', nome: v.nome ?? '', url: v.url ?? '',
      pais: v.pais || null, descricao: v.descricao || null }).subscribe({
      next: (l) => this.ref.close(l),
      error: (e: Error) => { this.salvando.set(false); const m = aplicarErrosCampos(this.form, e, ROTULOS); this.erros.set(m.length ? m : [e.message]); }
    });
  }
}
