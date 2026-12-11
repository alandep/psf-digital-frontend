import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { CdkDragDrop, DragDropModule, moveItemInArray } from '@angular/cdk/drag-drop';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';

import { ConstrutorHttpService, mensagemErroConstrutor } from '../../../services/construtor/construtor-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import {
  CampoTela, DefinicaoTela, ExemploTela, FONTE_LABEL, FonteReferencia, RascunhoTela, StatusTela, TIPO_CAMPO_LABEL, TipoCampo,
} from '../../../../types/telas-geradas';
import { FormularioDinamicoComponent } from '../shared/formulario-dinamico.component';

/**
 * Nova Tela / edição (Requisito 32): console de IA (Vertex AI) com 5 exemplos didáticos, editor de campos sobre o
 * esquema fechado e pré-visualização do formulário real. Salva como rascunho ou publica para o Tenant.
 * Abre em edição com `?id=` e a partir de um modelo com `?exemplo=`.
 */
@Component({
  selector: 'app-nova-tela',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, DragDropModule, MatButtonModule, MatCheckboxModule, MatChipsModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatProgressBarModule, MatSelectModule, MatSnackBarModule, MatTabsModule, MatTooltipModule,
    HasPermissionDirective, FormularioDinamicoComponent],
  templateUrl: './nova-tela.component.html',
  styleUrls: ['./nova-tela.component.scss'],
})
export class NovaTelaComponent implements OnInit {
  private readonly svc = inject(ConstrutorHttpService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  readonly tipos = (Object.keys(TIPO_CAMPO_LABEL) as TipoCampo[]).map((v) => ({ value: v, label: TIPO_CAMPO_LABEL[v] }));
  readonly fontes = (Object.keys(FONTE_LABEL) as FonteReferencia[]).map((v) => ({ value: v, label: FONTE_LABEL[v] }));
  readonly exemplos = signal<ExemploTela[]>([]);
  readonly campos = signal<CampoTela[]>([]);
  readonly colunas = signal<string[]>([]);
  readonly nome = signal('');
  readonly descricao = signal('');
  readonly icone = signal('web');
  readonly origem = signal<'MANUAL' | 'IA' | 'MODELO'>('MANUAL');
  readonly prompt = signal('');
  readonly avisos = signal<string[]>([]);
  readonly gerando = signal(false);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly editando = signal<number | null>(null);
  readonly definicao = computed<DefinicaoTela>(() => ({ campos: this.campos(), colunas: this.colunas() }));
  private telaId: string | null = null;
  private version: number | undefined;

  ngOnInit(): void {
    const q = this.route.snapshot.queryParamMap;
    this.svc.exemplos().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => {
        this.exemplos.set(l);
        const ex = l.find((e) => e.id === q.get('exemplo'));
        if (ex) this.usarExemplo(ex);
      },
      error: (e) => this.erro.set(mensagemErroConstrutor(e)),
    });
    const id = q.get('id');
    if (id) {
      this.svc.obter(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: (t) => {
          this.telaId = t.id; this.version = t.version;
          this.nome.set(t.nome); this.descricao.set(t.descricao ?? ''); this.icone.set(t.icone); this.origem.set(t.origem);
          this.campos.set(t.definicao.campos); this.colunas.set(t.definicao.colunas);
        },
        error: (e) => this.erro.set(mensagemErroConstrutor(e)),
      });
    }
  }

  usarExemplo(e: ExemploTela): void { this.prompt.set(e.prompt); this.aplicar(e.rascunho); }

  gerar(): void {
    const p = this.prompt().trim();
    if (p.length < 5 || this.gerando()) return;
    this.gerando.set(true);
    this.erro.set(null);
    this.svc.gerar(p).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => { this.gerando.set(false); this.aplicar(r); },
      error: (e) => { this.gerando.set(false); this.erro.set(mensagemErroConstrutor(e)); },
    });
  }

  private aplicar(r: RascunhoTela): void {
    if (!this.nome().trim() || !this.telaId) this.nome.set(r.nome);
    if (!this.descricao().trim() || !this.telaId) this.descricao.set(r.descricao ?? '');
    this.icone.set(r.icone || 'web');
    this.campos.set(r.definicao.campos);
    this.colunas.set(r.definicao.colunas);
    this.origem.set(r.origem);
    this.avisos.set(r.avisos ?? []);
    this.editando.set(null);
  }

  adicionarCampo(): void {
    const n = this.campos().length + 1;
    this.campos.set([...this.campos(), { chave: `campo${n}`, rotulo: `Campo ${n}`, tipo: 'TEXTO', obrigatorio: false, largura: 1, opcoes: [] }]);
    this.editando.set(this.campos().length - 1);
  }

  atualizar(i: number, patch: Partial<CampoTela>): void {
    const l = [...this.campos()];
    const novo = { ...l[i], ...patch };
    if (patch.tipo && patch.tipo !== 'REFERENCIA') novo.fonte = null;
    if (patch.tipo === 'REFERENCIA' && !novo.fonte) novo.fonte = 'CLIENTE';
    if (patch.tipo === 'TEXTO_LONGO') novo.largura = 2;
    l[i] = novo;
    this.campos.set(l);
  }

  opcoesTexto(c: CampoTela): string { return (c.opcoes ?? []).join('\n'); }
  definirOpcoes(i: number, texto: string): void {
    this.atualizar(i, { opcoes: texto.split('\n').map((s) => s.trim()).filter(Boolean).slice(0, 30) });
  }

  remover(i: number): void {
    const c = this.campos()[i];
    this.campos.set(this.campos().filter((_, j) => j !== i));
    this.colunas.set(this.colunas().filter((k) => k !== c.chave));
    this.editando.set(null);
  }

  soltar(ev: CdkDragDrop<CampoTela[]>): void {
    const l = [...this.campos()];
    moveItemInArray(l, ev.previousIndex, ev.currentIndex);
    this.campos.set(l);
  }

  alternarColuna(chave: string): void {
    const c = this.colunas();
    this.colunas.set(c.includes(chave) ? c.filter((x) => x !== chave) : c.length >= 8 ? c : [...c, chave]);
  }

  salvar(status: StatusTela): void {
    if (!this.nome().trim()) { this.erro.set('Informe o nome da tela.'); return; }
    if (this.campos().length === 0) { this.erro.set('Adicione ao menos um campo.'); return; }
    this.salvando.set(true);
    this.erro.set(null);
    const req = {
      nome: this.nome().trim(), descricao: this.descricao().trim() || null, icone: this.icone(), status, origem: this.origem(),
      campos: this.campos(), colunas: this.colunas(), version: this.version,
    };
    const obs = this.telaId ? this.svc.atualizar(this.telaId, req) : this.svc.criar(req);
    obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (t) => {
        this.salvando.set(false);
        this.snack.open(status === 'PUBLICADA' ? `Tela "${t.nome}" publicada.` : 'Rascunho salvo.', 'OK', { duration: 3000 });
        this.router.navigate(status === 'PUBLICADA' ? ['/home-logged/construtor/tela', t.id] : ['/home-logged/construtor/minhas-telas']);
      },
      error: (e) => { this.salvando.set(false); this.erro.set(mensagemErroConstrutor(e)); },
    });
  }

  tipoLabel(t: TipoCampo): string { return TIPO_CAMPO_LABEL[t]; }
  fonteLabel(f?: FonteReferencia | null): string { return f ? FONTE_LABEL[f] : ''; }
}
