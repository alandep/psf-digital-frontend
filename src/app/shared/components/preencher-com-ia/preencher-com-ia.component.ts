import { ChangeDetectionStrategy, Component, DestroyRef, EventEmitter, Input, Output, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Observable } from 'rxjs';
import { ConfiguracoesHttpService } from '../../../services/admin/configuracoes-http.service';

/** Sugestão de campo vinda do OCR: `value` já é o valor do controle; `warning` quando não foi resolvido. */
export interface SugestaoIa { field: string; readText: string; value: string | null; warning?: string | null; }

/** Resultado genérico de OCR devolvido pelos endpoints "Preencher com IA" das telas. */
export interface ResultadoPreenchimentoIa {
  ocrStatus: 'NAO_EXECUTADO' | 'CONCLUIDO' | 'FALHA' | 'SEM_FRANQUIA';
  score: number;
  needsReview: boolean;
  messages: string[];
  suggestions: SugestaoIa[];
}

/** Sugestões aceitas pelo usuário mais o resultado completo (para vínculo do anexo, quando houver). */
export interface AplicacaoIa<R extends ResultadoPreenchimentoIa = ResultadoPreenchimentoIa> {
  sugestoes: SugestaoIa[];
  resultado: R;
}

const ACEITOS = 'application/pdf,image/png,image/jpeg';
const MAX_BYTES = 15 * 1024 * 1024;

/**
 * Console "Preencher com IA" reutilizável (Requisito 31): o usuário envia um documento já preenchido, o backend
 * executa o OCR (Gemini na GCP) e devolve sugestões. Nada é aplicado sem revisão: o usuário marca os campos e
 * confirma. Falha ou franquia esgotada mantém o formulário manual utilizável.
 */
@Component({
  selector: 'app-preencher-com-ia',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatButtonModule, MatCheckboxModule, MatIconModule, MatProgressBarModule, MatTooltipModule],
  template: `
    <section class="ia-console" aria-label="Preencher com IA">
      <div class="ia-head">
        <mat-icon class="ia-icon">auto_awesome</mat-icon>
        <div class="ia-text">
          <strong>Preencher com IA</strong>
          <span>{{ descricao }}</span>
        </div>
        @if (descrever && iaAtiva()) {
          <button mat-stroked-button type="button" color="primary" [disabled]="processando() || disabled" (click)="modoTexto.set(!modoTexto())">
            <mat-icon>edit_note</mat-icon> Descrever em texto
          </button>
        }
        @if (enviar && ocrAtivo()) {
          <input #arquivo type="file" hidden [accept]="aceitos" (change)="aoEscolher(arquivo)">
          <button mat-stroked-button type="button" color="primary" [disabled]="processando() || disabled" (click)="arquivo.click()">
            <mat-icon>upload_file</mat-icon> {{ resultado() ? 'Enviar outro' : 'Enviar documento' }}
          </button>
        }
      </div>
      @if (modoTexto() && descrever) {
        <div class="ia-texto">
          <textarea #txt rows="3" maxlength="4000" [placeholder]="exemploTexto" aria-label="Descreva o registro"
            [disabled]="processando()"></textarea>
          <button mat-flat-button color="primary" type="button" [disabled]="processando() || disabled"
            (click)="aoDescrever(txt.value)"><mat-icon>auto_awesome</mat-icon> Gerar sugestões</button>
        </div>
      }
      @if (processando()) {
        <mat-progress-bar mode="indeterminate"></mat-progress-bar>
        <p class="ia-msg">{{ nomeArquivo() ? 'Lendo ' + nomeArquivo() + ' com OCR…' : 'Interpretando a descrição com IA…' }}</p>
      }
      @if (erro(); as e) { <p class="ia-msg ia-erro" role="alert"><mat-icon>error_outline</mat-icon>{{ e }}</p> }
      @if (resultado(); as r) {
        @for (m of r.messages; track m) { <p class="ia-msg ia-aviso"><mat-icon>info</mat-icon>{{ m }}</p> }
        @if (r.ocrStatus === 'CONCLUIDO') {
          <p class="ia-msg">Completude da leitura: <strong>{{ r.score }}%</strong>
            @if (r.needsReview) { <span class="ia-revisar"> — revise com atenção</span> }</p>
          @if (r.suggestions.length === 0) {
            <p class="ia-msg">Nenhum campo reconhecido no documento.</p>
          } @else {
            <ul class="ia-lista">
              @for (s of r.suggestions; track s.field) {
                <li [class.ia-sem-valor]="!s.value">
                  <mat-checkbox [checked]="marcados().has(s.field)" [disabled]="!s.value" (change)="alternar(s.field)">
                    <span class="ia-campo">{{ rotulo(s.field) }}</span>
                    <span class="ia-valor">{{ s.readText }}</span>
                  </mat-checkbox>
                  @if (s.warning) { <small class="ia-warn">{{ s.warning }}</small> }
                </li>
              }
            </ul>
            <div class="ia-acoes">
              <button mat-flat-button color="primary" type="button" [disabled]="marcados().size === 0" (click)="aplicar(r)">
                <mat-icon>done_all</mat-icon> Aplicar {{ marcados().size }} campo(s)
              </button>
            </div>
          }
        }
      }
    </section>
  `,
  styles: [`
    .ia-console { border: 1px dashed #7e57c2; border-radius: 10px; padding: 12px 14px; margin-bottom: 16px; background: #faf7ff; }
    .ia-head { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
    .ia-icon { color: #7e57c2; }
    .ia-text { display: flex; flex-direction: column; flex: 1; min-width: 200px; }
    .ia-text span { font-size: 12px; color: #616161; }
    .ia-msg { display: flex; align-items: center; gap: 6px; font-size: 13px; margin: 8px 0 0; }
    .ia-erro { color: #c62828; } .ia-aviso { color: #8d6e00; } .ia-revisar { color: #e65100; }
    .ia-lista { list-style: none; padding: 0; margin: 8px 0 0; display: grid; grid-template-columns: repeat(auto-fill, minmax(260px, 1fr)); gap: 4px 16px; }
    .ia-campo { font-weight: 600; margin-right: 6px; } .ia-valor { color: #424242; word-break: break-word; }
    .ia-sem-valor { opacity: .75; } .ia-warn { display: block; color: #c62828; margin-left: 40px; }
    .ia-acoes { display: flex; justify-content: flex-end; margin-top: 8px; }
    .ia-texto { display: flex; gap: 8px; align-items: flex-end; margin-top: 8px; }
    .ia-texto textarea { flex: 1; font: inherit; padding: 8px; border: 1px solid #b39ddb; border-radius: 8px; resize: vertical; }
  `],
})
export class PreencherComIaComponent<R extends ResultadoPreenchimentoIa = ResultadoPreenchimentoIa> {
  private readonly destroyRef = inject(DestroyRef);

  /** Chamada ao endpoint de OCR da tela. */
  @Input() enviar?: (file: File) => Observable<R>;
  /** Chamada ao endpoint de preenchimento por texto livre (console de IA), quando a tela oferece. */
  @Input() descrever?: (texto: string) => Observable<R>;
  @Input() exemploTexto = 'Ex.: descreva o registro em linguagem natural, com nomes, datas e valores.';
  /** Rótulos pt-BR dos campos (field → label). */
  @Input() rotulos: Record<string, string> = {};
  @Input() descricao = 'Envie o documento (PDF, PNG ou JPEG até 15 MB) e revise os campos sugeridos.';
  @Input() disabled = false;
  @Output() readonly aplicado = new EventEmitter<AplicacaoIa<R>>();

  readonly aceitos = ACEITOS;
  readonly processando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly resultado = signal<R | null>(null);
  readonly marcados = signal<Set<string>>(new Set());
  readonly nomeArquivo = signal('');
  readonly modoTexto = signal(false);
  /** Admin > Configurações: documentos.ocr_ativo e ia.assistente_ativo (padrão ativo). */
  readonly ocrAtivo = signal(true);
  readonly iaAtiva = signal(true);
  private readonly configuracoes = inject(ConfiguracoesHttpService);

  constructor() {
    this.configuracoes.efetivas().pipe(takeUntilDestroyed(this.destroyRef)).subscribe((c) => {
      this.ocrAtivo.set(c['documentos.ocr_ativo'] !== 'false');
      this.iaAtiva.set(c['ia.assistente_ativo'] !== 'false');
    });
  }

  aoEscolher(input: HTMLInputElement): void {
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    if (!ACEITOS.split(',').includes(file.type)) { this.erro.set('Formato não suportado. Envie PDF, PNG ou JPEG.'); return; }
    if (file.size > MAX_BYTES) { this.erro.set('O arquivo excede o limite de 15 MB.'); return; }
    this.erro.set(null);
    this.resultado.set(null);
    this.nomeArquivo.set(file.name);
    this.processando.set(true);
    if (!this.enviar) return;
    this.processar(this.enviar(file));
  }

  aoDescrever(texto: string): void {
    const t = (texto ?? '').trim();
    if (t.length < 5) { this.erro.set('Descreva o registro com pelo menos algumas palavras.'); return; }
    if (!this.descrever) return;
    this.erro.set(null);
    this.resultado.set(null);
    this.nomeArquivo.set('');
    this.processando.set(true);
    this.processar(this.descrever(t));
  }

  private processar(obs: Observable<R>): void {
    obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => {
        this.processando.set(false);
        this.resultado.set(r);
        this.marcados.set(new Set(r.suggestions.filter((s) => !!s.value).map((s) => s.field)));
      },
      error: (e: Error) => {
        this.processando.set(false);
        this.erro.set(e?.message || 'Falha ao processar o documento. Preencha manualmente.');
      },
    });
  }

  alternar(field: string): void {
    const s = new Set(this.marcados());
    if (s.has(field)) s.delete(field); else s.add(field);
    this.marcados.set(s);
  }

  aplicar(r: R): void {
    const sel = r.suggestions.filter((s) => s.value && this.marcados().has(s.field));
    this.aplicado.emit({ sugestoes: sel, resultado: r });
  }

  rotulo(field: string): string {
    return this.rotulos[field] ?? field;
  }
}
