import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { Clipboard, ClipboardModule } from '@angular/cdk/clipboard';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  Acao, Alvo, AutomacaoHttpService, CATEGORIA_LABEL, Catalogo, ConfigGatilho, ExemploRegra, Fato, GATILHO_LABEL, Gatilho,
  PRIORIDADE_LABEL, RegraEntrada, TipoAcao, mensagemErroAutomacao,
} from '../../../services/automacao/automacao-http.service';

const DIAS = ['Segunda', 'Terça', 'Quarta', 'Quinta', 'Sexta', 'Sábado', 'Domingo'];

/**
 * Criar Regra de Automação (assistente em 4 etapas): configuração básica, condição (catálogo fechado de fatos do EIP
 * com simulação sobre dados reais), ações (notificação, e-mail, webhook HTTPS) e revisão. Console de IA (Vertex AI)
 * com 5 exemplos didáticos. Abre em edição com `?id=`.
 */
@Component({
  selector: 'app-automacao-criar-regra',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, ClipboardModule, MatButtonModule, MatButtonToggleModule, MatChipsModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatProgressBarModule, MatSelectModule, MatSlideToggleModule, MatSnackBarModule, MatTabsModule, MatTooltipModule],
  templateUrl: './automacao-criar-regra.component.html',
  styleUrls: ['./automacao-criar-regra.component.scss'],
})
export class AutomacaoCriarRegraComponent implements OnInit {
  private readonly svc = inject(AutomacaoHttpService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly clipboard = inject(Clipboard);
  private readonly destroyRef = inject(DestroyRef);

  readonly dias = DIAS;
  readonly categoriaLabel = CATEGORIA_LABEL;
  readonly prioridadeLabel = PRIORIDADE_LABEL;
  readonly gatilhoLabel = GATILHO_LABEL;
  readonly gatilhos = Object.keys(GATILHO_LABEL) as Gatilho[];
  readonly catalogo = signal<Catalogo | null>(null);
  readonly exemplos = signal<ExemploRegra[]>([]);
  readonly etapa = signal(0);
  readonly prompt = signal('');
  readonly gerando = signal(false);
  readonly avisos = signal<string[]>([]);
  readonly salvando = signal(false);
  readonly simulando = signal(false);
  readonly simulacao = signal<Alvo[] | null>(null);
  readonly erro = signal<string | null>(null);
  readonly token = signal<{ token: string; url: string } | null>(null);

  readonly nome = signal('');
  readonly descricao = signal('');
  readonly categoria = signal('DOCUMENTOS');
  readonly prioridade = signal('MEDIA');
  readonly ativa = signal(true);
  readonly gatilho = signal<ConfigGatilho>({ tipo: 'AGENDAMENTO', frequencia: 'DIARIA', hora: '08:00', diaSemana: 1, intervalo: 60 });
  readonly fato = signal<string>('CERTIFICADO_VENCENDO');
  readonly parametros = signal<Record<string, number>>({});
  readonly acoes = signal<Acao[]>([{ tipo: 'NOTIFICAR', titulo: null, mensagem: null, destinatarios: [], url: null }]);
  private regraId: string | null = null;
  private version: number | null = null;

  readonly fatoAtual = computed<Fato | undefined>(() => this.catalogo()?.fatos.find((f) => f.codigo === this.fato()));
  readonly expressao = computed(() => {
    let e = this.fatoAtual()?.expressao ?? '';
    for (const [k, v] of Object.entries(this.parametros())) e = e.replace(`{${k}}`, String(v));
    return e;
  });
  readonly basicaValida = computed(() => this.nome().trim().length >= 3);
  readonly acoesValidas = computed(() => this.acoes().length > 0 && this.acoes().every((a) =>
    a.tipo === 'NOTIFICAR' || (a.tipo === 'EMAIL' && a.destinatarios.length > 0) || (a.tipo === 'WEBHOOK' && /^https:\/\/\S{4,}$/i.test(a.url ?? ''))));

  ngOnInit(): void {
    this.svc.catalogo().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (c) => { this.catalogo.set(c); if (!this.regraId) this.escolherFato(this.fato()); },
      error: (e) => this.erro.set(mensagemErroAutomacao(e)),
    });
    this.svc.exemplos().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => this.exemplos.set(l), error: () => undefined });
    const id = this.route.snapshot.queryParamMap.get('id');
    if (id) {
      this.svc.obter(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: (r) => {
          this.regraId = r.id; this.version = r.version;
          this.aplicar({ nome: r.nome, descricao: r.descricao, categoria: r.categoria, prioridade: r.prioridade, gatilho: r.gatilho,
            condicao: r.condicao, acoes: r.acoes, ativa: r.status !== 'PAUSADA' });
        },
        error: (e) => this.erro.set(mensagemErroAutomacao(e)),
      });
    }
  }

  get editando(): boolean { return !!this.regraId; }

  private aplicar(r: RegraEntrada): void {
    this.nome.set(r.nome);
    this.descricao.set(r.descricao ?? '');
    this.categoria.set(r.categoria);
    this.prioridade.set(r.prioridade);
    this.ativa.set(r.ativa !== false);
    this.gatilho.set({ frequencia: 'DIARIA', hora: '08:00', diaSemana: 1, intervalo: 60, ...r.gatilho });
    this.fato.set(r.condicao.fato);
    this.parametros.set({ ...r.condicao.parametros });
    this.acoes.set(r.acoes.map((a) => ({ ...a, destinatarios: a.destinatarios ?? [] })));
    this.simulacao.set(null);
  }

  usarExemplo(e: ExemploRegra): void { this.prompt.set(e.prompt); this.aplicar(e.regra); this.avisos.set([]); this.etapa.set(3); }

  gerar(): void {
    const p = this.prompt().trim();
    if (p.length < 5 || this.gerando()) return;
    this.gerando.set(true);
    this.svc.gerar(p).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => { this.gerando.set(false); this.aplicar(r.regra); this.avisos.set(r.avisos); this.etapa.set(3); },
      error: (e) => { this.gerando.set(false); this.erro.set(mensagemErroAutomacao(e)); },
    });
  }

  escolherFato(codigo: string): void {
    this.fato.set(codigo);
    const f = this.catalogo()?.fatos.find((x) => x.codigo === codigo);
    const p: Record<string, number> = {};
    for (const par of f?.parametros ?? []) p[par.chave] = this.parametros()[par.chave] ?? par.padrao;
    this.parametros.set(p);
    if (f && !this.editando) this.categoria.set(f.categoria);
    this.simulacao.set(null);
  }

  parametro(chave: string, v: number): void { this.parametros.set({ ...this.parametros(), [chave]: Number(v) }); this.simulacao.set(null); }
  gatilhoPatch(p: Partial<ConfigGatilho>): void { this.gatilho.set({ ...this.gatilho(), ...p }); }

  adicionarAcao(tipo: TipoAcao): void {
    if (this.acoes().length >= 5) return;
    this.acoes.set([...this.acoes(), { tipo, titulo: null, mensagem: null, destinatarios: [], url: null }]);
  }
  acaoPatch(i: number, p: Partial<Acao>): void { const l = [...this.acoes()]; l[i] = { ...l[i], ...p }; this.acoes.set(l); }
  removerAcao(i: number): void { this.acoes.set(this.acoes().filter((_, j) => j !== i)); }
  emails(i: number, texto: string): void {
    this.acaoPatch(i, { destinatarios: texto.split(/[,;\s]+/).map((s) => s.trim().toLowerCase()).filter((s) => /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(s)).slice(0, 10) });
  }

  simular(): void {
    this.simulando.set(true);
    this.svc.simular({ fato: this.fato(), parametros: this.parametros() }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.simulando.set(false); this.simulacao.set(l); },
      error: (e) => { this.simulando.set(false); this.erro.set(mensagemErroAutomacao(e)); },
    });
  }

  descreverGatilho(): string {
    const g = this.gatilho();
    switch (g.tipo) {
      case 'WEBHOOK': return 'Ao receber chamada no webhook';
      case 'EVENTO': return `Novos casos, verificado a cada ${g.intervalo ?? 15} min`;
      case 'CONDICAO': return `Enquanto a condição persistir, a cada ${g.intervalo ?? 15} min`;
      default:
        return g.frequencia === 'DIARIA' ? `Diariamente às ${g.hora}` : g.frequencia === 'SEMANAL' ? `${DIAS[(g.diaSemana ?? 1) - 1]} às ${g.hora}`
          : g.frequencia === 'HORAS' ? `A cada ${g.intervalo} h` : `A cada ${g.intervalo} min`;
    }
  }

  salvar(): void {
    if (!this.basicaValida()) { this.etapa.set(0); return; }
    if (!this.acoesValidas()) { this.etapa.set(2); this.erro.set('Revise as ações: e-mail exige destinatário e webhook exige URL HTTPS.'); return; }
    const g = this.gatilho();
    const req: RegraEntrada = {
      nome: this.nome().trim(), descricao: this.descricao().trim() || null, categoria: this.categoria(), prioridade: this.prioridade(),
      gatilho: { tipo: g.tipo, frequencia: g.tipo === 'AGENDAMENTO' ? g.frequencia : null, hora: g.hora, diaSemana: g.diaSemana, intervalo: g.intervalo },
      condicao: { fato: this.fato(), parametros: this.parametros() }, acoes: this.acoes(), ativa: this.ativa(), version: this.version,
    };
    this.salvando.set(true);
    this.erro.set(null);
    const obs = this.regraId ? this.svc.atualizar(this.regraId, req) : this.svc.criar(req);
    obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (s) => {
        this.salvando.set(false);
        if (s.webhookToken) { this.token.set({ token: s.webhookToken, url: this.svc.webhookBase() + s.webhookUrl }); this.regraId = s.regra.id; this.version = s.regra.version; return; }
        this.snack.open('Regra salva.', 'OK', { duration: 3000 });
        this.router.navigate(['/home-logged/automacao/regras-ativas']);
      },
      error: (e) => { this.salvando.set(false); this.erro.set(mensagemErroAutomacao(e)); },
    });
  }

  copiar(t: string): void { this.clipboard.copy(t); this.snack.open('Copiado.', 'OK', { duration: 1500 }); }
  concluir(): void { this.router.navigate(['/home-logged/automacao/regras-ativas']); }
}
