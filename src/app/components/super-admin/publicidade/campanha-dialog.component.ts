import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import { parseIsoDate, toIsoDate } from '../../../shared/date/date-utils';
import { aplicarErrosCampos } from '../../../services/http-erro';
import { Anunciante, Campanha, MODELOS, POSICIONAMENTOS, PublicidadeHttpService } from '../../../services/super-admin/publicidade-http.service';

const ROTULOS: Record<string, string> = {
  anuncianteId: 'Anunciante', nome: 'Nome', posicionamento: 'Posicionamento', inicio: 'Início', fim: 'Término', urlDestino: 'URL de destino',
  titulo: 'Título', descricao: 'Descrição', cta: 'Botão', modelo: 'Modelo de cobrança', precoUnitario: 'Valor'
};

export interface CampanhaDialogData { campanha: Campanha | null; anunciantes: Anunciante[]; }

/** Campanha: anunciante (combo), posicionamento no EIP Intelligence, período (calendário), cobrança e criativo com IA. */
@Component({
  selector: 'app-campanha-dialog',
  standalone: true,
  imports: [CommonModule, FormsModule, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule,
    MatSelectModule, MatDatepickerModule, MatIconModule, MatProgressBarModule],
  providers: [...PT_BR_DATE_PROVIDERS],
  template: `
    <h2 mat-dialog-title>{{ data.campanha ? 'Editar campanha' : 'Nova campanha' }}</h2>
    @if (salvando() || gerando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      <form [formGroup]="form" class="grid">
        <mat-form-field appearance="outline"><mat-label>Anunciante</mat-label>
          <mat-select formControlName="anuncianteId" required>
            @for (a of anunciantesAtivos; track a.id) { <mat-option [value]="a.id">{{ a.nomeFantasia }}</mat-option> }
          </mat-select><mat-error>{{ msg('anuncianteId', 'Selecione o anunciante') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Nome da campanha</mat-label>
          <input matInput formControlName="nome" maxlength="120" required><mat-error>{{ msg('nome', 'Informe o nome') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Posicionamento</mat-label>
          <mat-select formControlName="posicionamento" required>
            @for (p of posicionamentos; track p.valor) { <mat-option [value]="p.valor">{{ p.rotulo }}</mat-option> }
          </mat-select>
          <mat-hint>Somente áreas do EIP Intelligence</mat-hint></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>URL de destino</mat-label>
          <input matInput formControlName="urlDestino" maxlength="500" placeholder="https://" required>
          <mat-error>{{ msg('urlDestino', 'URL inválida') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Início</mat-label>
          <input matInput [matDatepicker]="di" formControlName="inicio" placeholder="dd/mm/aaaa" required>
          <mat-datepicker-toggle matIconSuffix [for]="di"></mat-datepicker-toggle><mat-datepicker #di></mat-datepicker>
          <mat-error>{{ msg('inicio', 'Informe a data') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Término</mat-label>
          <input matInput [matDatepicker]="df" formControlName="fim" [min]="form.value.inicio" placeholder="dd/mm/aaaa" required>
          <mat-datepicker-toggle matIconSuffix [for]="df"></mat-datepicker-toggle><mat-datepicker #df></mat-datepicker>
          <mat-error>{{ msg('fim', 'Informe a data') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Modelo de cobrança</mat-label>
          <mat-select formControlName="modelo">
            @for (m of modelos; track m.valor) { <mat-option [value]="m.valor">{{ m.rotulo }}</mat-option> }
          </mat-select></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>{{ form.value.modelo === 'CPM' ? 'Valor por mil impressões (R$)' : form.value.modelo === 'CPC' ? 'Valor por clique (R$)' : 'Valor da campanha (R$)' }}</mat-label>
          <input matInput type="number" min="0" step="0.01" formControlName="precoUnitario" required>
          <mat-error>{{ msg('precoUnitario', 'Informe um valor válido') }}</mat-error></mat-form-field>

        <div class="full criativo">
          <strong><mat-icon>auto_awesome</mat-icon> Criativo</strong>
          <div class="briefing">
            <mat-form-field appearance="outline" class="flex"><mat-label>Briefing para a IA (oferta, público, diferencial)</mat-label>
              <textarea matInput rows="2" maxlength="1500" [(ngModel)]="briefing" [ngModelOptions]="{ standalone: true }"></textarea></mat-form-field>
            <button mat-stroked-button color="primary" type="button" (click)="gerar()" [disabled]="gerando() || briefing.trim().length < 10">
              <mat-icon>auto_awesome</mat-icon> Gerar com IA</button>
          </div>
          @if (avisoIa()) { <small class="aviso">{{ avisoIa() }}</small> }
        </div>
        <mat-form-field appearance="outline" class="full"><mat-label>Título</mat-label>
          <input matInput formControlName="titulo" maxlength="80" required><mat-hint align="end">{{ form.value.titulo?.length || 0 }}/80</mat-hint>
          <mat-error>{{ msg('titulo', 'Informe o título') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline" class="full"><mat-label>Descrição</mat-label>
          <textarea matInput rows="2" formControlName="descricao" maxlength="200"></textarea>
          <mat-hint align="end">{{ form.value.descricao?.length || 0 }}/200</mat-hint></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Texto do botão</mat-label>
          <input matInput formControlName="cta" maxlength="30" placeholder="Saiba mais"></mat-form-field>
        <div class="preview">
          <span class="tag">PATROCINADO</span>
          <div class="adv">{{ nomeAnunciante() }}</div>
          <h4>{{ form.value.titulo || 'Título do anúncio' }}</h4>
          <p>{{ form.value.descricao || 'Descrição do anúncio' }}</p>
          <span class="cta">{{ form.value.cta || 'Saiba mais' }}</span>
        </div>
      </form>
      @if (erros().length) { <div class="erro"><mat-icon>error_outline</mat-icon> {{ erros().join(' • ') }}</div> }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close [disabled]="salvando()">Cancelar</button>
      <button mat-raised-button color="primary" (click)="salvar()" [disabled]="salvando() || form.invalid">Salvar</button>
    </mat-dialog-actions>
  `,
  styles: [`.grid { display: grid; grid-template-columns: 1fr 1fr; gap: 0 12px; margin-top: 8px; } .full { grid-column: 1 / -1; }
    mat-dialog-content { min-width: min(760px, 92vw); }
    .criativo { border-top: 1px solid #eee; padding-top: 8px; margin-bottom: 8px; } .criativo strong { display: flex; gap: 6px; align-items: center; color: #5e35b1; }
    .briefing { display: flex; gap: 8px; align-items: center; } .flex { flex: 1; } .aviso { color: #5e35b1; }
    .preview { border: 1px dashed #b0bec5; border-radius: 8px; padding: 10px 12px; background: #fafafa; }
    .preview .tag { font-size: 10px; font-weight: 700; color: #ef6c00; letter-spacing: .5px; } .preview .adv { font-size: 12px; color: #757575; }
    .preview h4 { margin: 4px 0; } .preview p { margin: 0 0 6px; font-size: 13px; } .preview .cta { font-size: 13px; color: #1565c0; font-weight: 500; }
    .erro { display: flex; gap: 6px; align-items: center; color: #c62828; font-size: 13px; }`]
})
export class CampanhaDialogComponent {
  data = inject<CampanhaDialogData>(MAT_DIALOG_DATA);
  private ref = inject(MatDialogRef<CampanhaDialogComponent>);
  private http = inject(PublicidadeHttpService);
  private fb = inject(FormBuilder);
  readonly posicionamentos = POSICIONAMENTOS;
  readonly modelos = MODELOS;
  readonly salvando = signal(false);
  readonly gerando = signal(false);
  readonly erros = signal<string[]>([]);
  readonly avisoIa = signal<string | null>(null);
  readonly anunciantesAtivos = this.data.anunciantes.filter((a) => a.status === 'ACTIVE' || a.id === this.data.campanha?.anuncianteId);
  briefing = '';
  private c = this.data.campanha;
  form = this.fb.group({
    anuncianteId: [this.c?.anuncianteId ?? '', Validators.required],
    nome: [this.c?.nome ?? '', Validators.required],
    posicionamento: [this.c?.posicionamento && POSICIONAMENTOS.some((p) => p.valor === this.c!.posicionamento) ? this.c.posicionamento : 'HOME_INTELLIGENCE',
      Validators.required],
    urlDestino: [this.c?.urlDestino ?? '', Validators.required],
    inicio: [parseIsoDate(this.c?.inicio ?? null) as Date | null, Validators.required],
    fim: [parseIsoDate(this.c?.fim ?? null) as Date | null, Validators.required],
    modelo: [this.c?.modelo ?? 'CPM'],
    precoUnitario: [this.c?.precoUnitario ?? 0, [Validators.required, Validators.min(0)]],
    titulo: [this.c?.titulo ?? '', Validators.required],
    descricao: [this.c?.descricao ?? ''],
    cta: [this.c?.cta ?? '']
  });

  nomeAnunciante(): string {
    return this.data.anunciantes.find((a) => a.id === this.form.value.anuncianteId)?.nomeFantasia ?? 'Anunciante';
  }

  msg(campo: string, padrao: string): string {
    return (this.form.get(campo)?.getError('servidor') as string) ?? padrao;
  }

  gerar(): void {
    this.gerando.set(true);
    this.http.criativo(this.form.value.anuncianteId || null, this.briefing, this.form.value.posicionamento ?? 'HOME_INTELLIGENCE').subscribe({
      next: (r) => {
        this.gerando.set(false);
        this.form.patchValue({ titulo: r.titulo, descricao: r.descricao ?? '', cta: r.cta ?? '' });
        this.avisoIa.set(r.aviso);
      },
      error: (e: Error) => { this.gerando.set(false); this.avisoIa.set(e.message); }
    });
  }

  salvar(): void {
    this.salvando.set(true);
    this.erros.set([]);
    const v = this.form.getRawValue();
    this.http.salvarCampanha(this.c?.id ?? null, {
      anuncianteId: v.anuncianteId ?? '', nome: v.nome ?? '', posicionamento: v.posicionamento ?? '', inicio: toIsoDate(v.inicio),
      fim: toIsoDate(v.fim), urlDestino: v.urlDestino ?? '', titulo: v.titulo ?? '', descricao: v.descricao || null, cta: v.cta || null,
      modelo: v.modelo ?? 'CPM', precoUnitario: Number(v.precoUnitario ?? 0)
    }).subscribe({
      next: (r) => this.ref.close(r),
      error: (e: Error) => { this.salvando.set(false); const l = aplicarErrosCampos(this.form, e, ROTULOS); this.erros.set(l.length ? l : [e.message]); }
    });
  }
}
