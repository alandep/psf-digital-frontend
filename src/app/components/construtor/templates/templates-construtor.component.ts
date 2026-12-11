import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';

import { ConstrutorHttpService, mensagemErroConstrutor } from '../../../services/construtor/construtor-http.service';
import { ExemploTela, FONTE_LABEL, TIPO_CAMPO_LABEL } from '../../../../types/telas-geradas';

/** Modelos didáticos do construtor: 5 telas comuns em exportação, prontas para personalizar. */
@Component({
  selector: 'app-templates-construtor',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, MatButtonModule, MatCardModule, MatIconModule, MatProgressBarModule],
  template: `
    <div class="tp">
      @if (carregando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
      <div class="hero"><h1><mat-icon>dashboard_customize</mat-icon> Modelos de Telas</h1>
        <p>Telas comuns no dia a dia da exportação. Use como estão ou personalize antes de publicar.</p></div>
      @if (erro(); as e) { <div class="page-error"><mat-icon>error_outline</mat-icon>{{ e }}</div> }
      <div class="grid">
        @for (e of exemplos(); track e.id) {
          <mat-card class="card">
            <div class="head"><mat-icon>{{ e.icone }}</mat-icon><h3>{{ e.nome }}</h3></div>
            <p class="desc">{{ e.descricao }}</p>
            <ul>@for (c of e.rascunho.definicao.campos.slice(0, 6); track c.chave) {
              <li><b>{{ c.rotulo }}</b>@if (c.obrigatorio) {<span class="req">*</span>} <span class="muted">{{ c.fonte ? fontes[c.fonte] : tipos[c.tipo] }}</span></li>
            }</ul>
            @if (e.rascunho.definicao.campos.length > 6) { <p class="muted">+ {{ e.rascunho.definicao.campos.length - 6 }} campos</p> }
            <a mat-flat-button color="primary" [routerLink]="['/home-logged/construtor/nova-tela']" [queryParams]="{ exemplo: e.id }"><mat-icon>edit_note</mat-icon> Usar modelo</a>
          </mat-card>
        }
      </div>
    </div>`,
  styles: [`
    .tp { padding: 24px; max-width: 1400px; margin: 0 auto; }
    .hero { background: linear-gradient(135deg, #1565c0, #1e88e5); color: #fff; border-radius: 16px; padding: 22px 26px; margin-bottom: 16px;
      h1 { display: flex; gap: 8px; align-items: center; margin: 0; } p { margin: 6px 0 0; opacity: .9; } }
    .page-error { display: flex; gap: 8px; align-items: center; background: #ffebee; color: #b71c1c; padding: 10px 14px; border-radius: 8px; margin-bottom: 12px; }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(300px, 1fr)); gap: 16px; }
    .card { padding: 18px; display: flex; flex-direction: column; gap: 6px; .head { display: flex; gap: 8px; align-items: center; mat-icon { color: #1565c0; } h3 { margin: 0; } } }
    .desc { color: #546e7a; margin: 0; } ul { padding-left: 18px; margin: 4px 0; font-size: 13px; flex: 1; } .req { color: #c62828; } .muted { color: #9e9e9e; font-size: 12px; }
  `],
})
export class TemplatesConstrutorComponent implements OnInit {
  private readonly svc = inject(ConstrutorHttpService);
  private readonly destroyRef = inject(DestroyRef);
  readonly tipos = TIPO_CAMPO_LABEL;
  readonly fontes = FONTE_LABEL;
  readonly exemplos = signal<ExemploTela[]>([]);
  readonly carregando = signal(true);
  readonly erro = signal<string | null>(null);

  ngOnInit(): void {
    this.svc.exemplos().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.exemplos.set(l); this.carregando.set(false); },
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroConstrutor(e)); },
    });
  }
}
