import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';

import {
  Artigo, ArtigoDetalhe, ConhecimentoHttpService, NIVEL_LABEL, NivelArtigo, TIPO_ARTIGO_LABEL, TipoArtigo,
} from '../../../services/conhecimento/conhecimento-http.service';
import { aplicarErrosCampos } from '../../../services/http-erro';
import { MarkdownSimplesPipe } from '../../../shared/pipes/markdown-simples.pipe';

const ROTULOS: Record<string, string> = {
  tipo: 'Tipo', titulo: 'Título', resumo: 'Resumo', conteudo: 'Conteúdo', nivel: 'Nível', tags: 'Tags', videoUrl: 'Link do vídeo',
};

/** Novo artigo / edição de artigo do Tenant, com "Rascunho com IA" (Vertex AI) e pré-visualização. */
@Component({
  selector: 'app-artigo-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule,
    MatProgressBarModule, MatSelectModule, MarkdownSimplesPipe],
  template: `
    <div class="dlg-head"><mat-icon>edit_note</mat-icon><div><h2>{{ det ? 'Editar Artigo' : 'Novo Artigo' }}</h2>
      <p>Conteúdo da sua equipe, visível só para a sua empresa</p></div>
      <button mat-icon-button (click)="ref.close()" aria-label="Fechar"><mat-icon>close</mat-icon></button></div>
    @if (ocupado()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (!det) {
        <section class="ia">
          <mat-icon>auto_awesome</mat-icon>
          <mat-form-field appearance="outline" class="flex"><mat-label>Rascunho com IA: descreva o tema</mat-label>
            <input matInput #tema maxlength="400" placeholder="Ex.: Como conferir pesos entre packing list, invoice e BL"></mat-form-field>
          <button mat-stroked-button color="primary" [disabled]="ocupado()" (click)="rascunho(tema.value)">Gerar rascunho</button>
        </section>
        @for (a of avisos(); track a) { <p class="aviso"><mat-icon>info</mat-icon>{{ a }}</p> }
      }
      @if (erro(); as e) { <div class="form-error" role="alert"><mat-icon>error_outline</mat-icon><div>{{ e }}
        @if (errosCampos().length) { <ul>@for (m of errosCampos(); track m) { <li>{{ m }}</li> }</ul> }</div></div> }
      <form [formGroup]="form" class="grid">
        <mat-form-field appearance="outline"><mat-label>Tipo</mat-label>
          <mat-select formControlName="tipo">@for (t of tipos; track t) { <mat-option [value]="t">{{ tipoLabel[t] }}</mat-option> }</mat-select></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Nível</mat-label>
          <mat-select formControlName="nivel">@for (n of niveis; track n) { <mat-option [value]="n">{{ nivelLabel[n] }}</mat-option> }</mat-select></mat-form-field>
        <mat-form-field appearance="outline" class="span-2"><mat-label>Título</mat-label>
          <input matInput formControlName="titulo" maxlength="160" required><mat-error>{{ msg('titulo', 'Mínimo 5 caracteres.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline" class="span-2"><mat-label>Resumo</mat-label>
          <input matInput formControlName="resumo" maxlength="300" required><mat-error>{{ msg('resumo', 'Mínimo 10 caracteres.') }}</mat-error></mat-form-field>
        @if (form.controls.tipo.value === 'VIDEO') {
          <mat-form-field appearance="outline" class="span-2"><mat-label>Link do vídeo (YouTube ou Vimeo, HTTPS)</mat-label>
            <input matInput formControlName="videoUrl" placeholder="https://www.youtube.com/watch?v=..."><mat-error>{{ msg('videoUrl', 'Link inválido.') }}</mat-error></mat-form-field>
        }
        <mat-form-field appearance="outline" class="span-2"><mat-label>Conteúdo (Markdown: ## título, - lista, **negrito**)</mat-label>
          <textarea matInput rows="10" formControlName="conteudo" maxlength="20000" required></textarea>
          <mat-error>{{ msg('conteudo', 'Mínimo 20 caracteres.') }}</mat-error></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Tags (separadas por vírgula)</mat-label><input matInput formControlName="tags" maxlength="400"></mat-form-field>
        <mat-form-field appearance="outline"><mat-label>Autor</mat-label><input matInput formControlName="autor" maxlength="80"></mat-form-field>
      </form>
      @if (form.controls.conteudo.value) {
        <h4 class="prev-t">Pré-visualização</h4>
        <div class="prev" [innerHTML]="form.controls.conteudo.value | markdownSimples"></div>
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button (click)="ref.close()">Cancelar</button>
      <button mat-flat-button color="primary" [disabled]="ocupado()" (click)="salvar()"><mat-icon>publish</mat-icon> Publicar</button>
    </mat-dialog-actions>`,
  styles: [`
    .dlg-head { display: flex; align-items: center; gap: 12px; padding: 16px 24px 8px; mat-icon { color: #1565c0; } div { flex: 1; }
      h2 { margin: 0; color: #1565c0; } p { margin: 2px 0 0; color: #757575; font-size: 13px; } }
    .ia { display: flex; gap: 8px; align-items: center; background: #faf7ff; border: 1px dashed #7e57c2; border-radius: 10px; padding: 8px 12px 0;
      > mat-icon { color: #7e57c2; } .flex { flex: 1; } }
    .aviso { display: flex; align-items: center; gap: 6px; color: #8d6e00; font-size: 13px; }
    .grid { display: grid; grid-template-columns: 1fr 1fr; gap: 4px 16px; padding-top: 8px; } .span-2 { grid-column: span 2; }
    .prev-t { margin: 8px 0 4px; color: #455a64; } .prev { border: 1px solid #eee; border-radius: 8px; padding: 8px 16px; max-height: 240px; overflow: auto; }
    .form-error { display: flex; gap: 8px; background: #ffebee; color: #b71c1c; padding: 10px; border-radius: 8px; margin: 8px 0; ul { margin: 4px 0 0; padding-left: 18px; } }
  `],
})
export class ArtigoDialogComponent {
  readonly ref = inject<MatDialogRef<ArtigoDialogComponent, boolean>>(MatDialogRef);
  readonly det = inject<{ detalhe?: ArtigoDetalhe } | null>(MAT_DIALOG_DATA, { optional: true })?.detalhe;
  private readonly svc = inject(ConhecimentoHttpService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly a: Artigo | undefined = this.det?.artigo;

  readonly tipos = Object.keys(TIPO_ARTIGO_LABEL) as TipoArtigo[];
  readonly niveis = Object.keys(NIVEL_LABEL) as NivelArtigo[];
  readonly tipoLabel: Record<string, string | undefined> = TIPO_ARTIGO_LABEL;
  readonly nivelLabel: Record<string, string | undefined> = NIVEL_LABEL;
  readonly ocupado = signal(false);
  readonly erro = signal<string | null>(null);
  readonly errosCampos = signal<string[]>([]);
  readonly avisos = signal<string[]>([]);
  private origem: 'MANUAL' | 'IA' = this.a?.origem ?? 'MANUAL';

  readonly form = new FormGroup({
    tipo: new FormControl<TipoArtigo>(this.a?.tipo ?? 'DOCUMENTACAO', { nonNullable: true }),
    nivel: new FormControl<NivelArtigo>(this.a?.nivel ?? 'BASICO', { nonNullable: true }),
    titulo: new FormControl(this.a?.titulo ?? '', { nonNullable: true, validators: [Validators.required, Validators.minLength(5)] }),
    resumo: new FormControl(this.a?.resumo ?? '', { nonNullable: true, validators: [Validators.required, Validators.minLength(10)] }),
    conteudo: new FormControl(this.det?.conteudo ?? '', { nonNullable: true, validators: [Validators.required, Validators.minLength(20)] }),
    videoUrl: new FormControl(this.a?.videoUrl ?? '', { nonNullable: true }),
    tags: new FormControl(this.a?.tags.join(', ') ?? '', { nonNullable: true }),
    autor: new FormControl(this.a?.autor ?? '', { nonNullable: true }),
  });

  rascunho(tema: string): void {
    if ((tema ?? '').trim().length < 5) { this.erro.set('Descreva o tema com pelo menos 5 caracteres.'); return; }
    this.ocupado.set(true);
    this.erro.set(null);
    this.svc.rascunho(tema, this.form.controls.tipo.value).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => {
        this.ocupado.set(false);
        this.avisos.set(r.avisos);
        this.origem = r.origem === 'IA' ? 'IA' : 'MANUAL';
        this.form.patchValue({ tipo: r.tipo, nivel: r.nivel, titulo: r.titulo, resumo: r.resumo, conteudo: r.conteudo, tags: r.tags });
      },
      error: (e: Error) => { this.ocupado.set(false); this.erro.set(e.message); },
    });
  }

  msg(campo: string, padrao: string): string {
    return (this.form.get(campo)?.getError('servidor') as string) ?? padrao;
  }

  salvar(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.ocupado()) return;
    const v = this.form.getRawValue();
    const req = { ...v, videoUrl: v.tipo === 'VIDEO' ? v.videoUrl : null, origem: this.origem, version: this.a?.version };
    this.ocupado.set(true);
    this.erro.set(null);
    const obs = this.a ? this.svc.atualizar(this.a.id, req) : this.svc.criar(req);
    obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.ocupado.set(false); this.ref.close(true); },
      error: (e: Error) => { this.ocupado.set(false); this.errosCampos.set(aplicarErrosCampos(this.form, e, ROTULOS)); this.erro.set(e.message); },
    });
  }
}
