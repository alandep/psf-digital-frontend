import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { debounceTime, finalize } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatDividerModule } from '@angular/material/divider';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  Artigo, ArtigoDetalhe, ConhecimentoHttpService, ConhecimentoKpis, Destaques, NIVEL_LABEL, RespostaIa, TIPO_ARTIGO_ICONE,
  TIPO_ARTIGO_LABEL,
} from '../../../services/conhecimento/conhecimento-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { MarkdownSimplesPipe } from '../../../shared/pipes/markdown-simples.pipe';
import { ArtigoDialogComponent } from './artigo-dialog.component';

const ABAS = ['', 'DOCUMENTACAO', 'FAQ', 'VIDEO', 'BOAS_PRATICAS'];
const CLASSE_NIVEL: Record<string, string> = { BASICO: 'diff-basic', INTERMEDIARIO: 'diff-intermediate', AVANCADO: 'diff-advanced' };

/** Central de Conhecimento integrada a /bff/conhecimento, com "Pergunte à Central" (IA com fontes citadas). Sem mock. */
@Component({
  selector: 'app-knowledge-center',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, ReactiveFormsModule, MatButtonModule, MatCardModule, MatChipsModule, MatDialogModule, MatDividerModule,
    MatFormFieldModule, MatIconModule, MatInputModule, MatProgressBarModule, MatSnackBarModule, MatTabsModule, MatTooltipModule,
    HasPermissionDirective, MarkdownSimplesPipe],
  templateUrl: './knowledge-center.component.html',
  styleUrls: ['./knowledge-center.component.scss', './knowledge-center.integracao.scss'],
})
export class KnowledgeCenterComponent implements OnInit {
  private readonly api = inject(ConhecimentoHttpService);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly destroyRef = inject(DestroyRef);

  readonly artigos = signal<Artigo[]>([]);
  readonly kpis = signal<ConhecimentoKpis | null>(null);
  readonly destaques = signal<Destaques | null>(null);
  readonly detalhe = signal<ArtigoDetalhe | null>(null);
  readonly video = signal<SafeResourceUrl | null>(null);
  readonly resposta = signal<RespostaIa | null>(null);
  readonly perguntando = signal(false);
  readonly carregando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly aba = signal(0);
  readonly busca = new FormControl('', { nonNullable: true });
  readonly pergunta = new FormControl('', { nonNullable: true });
  readonly tipoLabel: Record<string, string | undefined> = TIPO_ARTIGO_LABEL;
  readonly tipoIcone: Record<string, string | undefined> = TIPO_ARTIGO_ICONE;
  readonly nivelLabel: Record<string, string | undefined> = NIVEL_LABEL;
  readonly abas = ['Todos', 'Documentação', 'FAQ', 'Vídeo Tutorial', 'Boas Práticas'];
  readonly estrelas = [1, 2, 3, 4, 5];

  ngOnInit(): void {
    this.busca.valueChanges.pipe(debounceTime(300), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregarLista());
    this.carregar();
  }

  carregar(): void {
    this.api.kpis().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (k) => this.kpis.set(k), error: () => undefined });
    this.api.destaques().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (d) => this.destaques.set(d), error: () => undefined });
    this.carregarLista();
  }

  carregarLista(): void {
    this.carregando.set(true);
    this.erro.set(null);
    this.api.artigos({ q: this.busca.value, tipo: ABAS[this.aba()] }).pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (l) => this.artigos.set(l), error: (e: Error) => { this.artigos.set([]); this.erro.set(e.message); } });
  }

  trocarAba(i: number): void { this.aba.set(i); this.carregarLista(); }

  abrir(a: { id: string }): void {
    this.carregando.set(true);
    this.api.abrir(a.id).pipe(finalize(() => this.carregando.set(false))).subscribe({
      next: (d) => {
        this.detalhe.set(d);
        this.video.set(this.embed(d.artigo.videoUrl));
        window.scrollTo({ top: 0, behavior: 'smooth' });
      },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 4000 }),
    });
  }

  fechar(): void { this.detalhe.set(null); this.video.set(null); this.carregar(); }

  avaliar(nota: number): void {
    const d = this.detalhe();
    if (!d) return;
    this.api.avaliar(d.artigo.id, nota).subscribe({
      next: () => { this.detalhe.set({ ...d, minhaNota: nota }); this.snack.open('Obrigado pela avaliação!', 'OK', { duration: 2500 }); },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 4000 }),
    });
  }

  perguntar(): void {
    const p = this.pergunta.value.trim();
    if (p.length < 5) { this.snack.open('Escreva a pergunta com pelo menos 5 caracteres.', 'OK', { duration: 3000 }); return; }
    this.perguntando.set(true);
    this.api.perguntar(p).pipe(finalize(() => this.perguntando.set(false))).subscribe({
      next: (r) => this.resposta.set(r),
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 4000 }),
    });
  }

  novo(): void { this.editar(); }

  editar(d?: ArtigoDetalhe): void {
    this.dialog.open(ArtigoDialogComponent, { width: '860px', maxHeight: '92vh', data: { detalhe: d } }).afterClosed().subscribe((ok) => {
      if (!ok) return;
      this.snack.open(d ? 'Artigo atualizado.' : 'Artigo publicado.', 'OK', { duration: 3000 });
      if (d) this.abrir(d.artigo); else this.carregar();
    });
  }

  remover(d: ArtigoDetalhe): void {
    if (!confirm(`Excluir o artigo "${d.artigo.titulo}"?`)) return;
    this.api.remover(d.artigo.id).subscribe({
      next: () => { this.snack.open('Artigo excluído.', 'OK', { duration: 3000 }); this.fechar(); },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 4000 }),
    });
  }

  irPara(rota: string): void { this.router.navigateByUrl(rota); }

  classeNivel(n: string): string { return CLASSE_NIVEL[n] ?? ''; }

  /** Só YouTube/Vimeo (o backend já valida); converte para a URL de incorporação. */
  private embed(url: string | null): SafeResourceUrl | null {
    if (!url) return null;
    let id: RegExpMatchArray | null;
    let src: string | null = null;
    if ((id = url.match(/(?:youtube\.com\/watch\?v=|youtu\.be\/|youtube\.com\/embed\/)([\w-]{6,20})/))) src = `https://www.youtube-nocookie.com/embed/${id[1]}`;
    else if ((id = url.match(/vimeo\.com\/(?:video\/)?(\d{5,12})/))) src = `https://player.vimeo.com/video/${id[1]}`;
    return src ? this.sanitizer.bypassSecurityTrustResourceUrl(src) : null;
  }
}
