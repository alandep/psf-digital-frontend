import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { DecimalPipe } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { finalize, startWith } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  AGREGACAO_LABEL, Agregacao, ConsultaExplorer, ConsultaRapida, ConsultaSalva, DataExplorerHttpService, DatasetExplorer,
  PlanoExplorer, ResultadoExplorer,
} from '../../../services/analytics/data-explorer-http.service';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { parseIsoDate, toIsoDate } from '../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';

/** Data Explorer integrado a /bff/bi/explorer: catálogo fechado, consulta por IA e consultas salvas. Sem mock. */
@Component({
  selector: 'app-data-explorer',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  providers: [...PT_BR_DATE_PROVIDERS],
  imports: [DecimalPipe, ReactiveFormsModule, MatButtonModule, MatCardModule, MatDatepickerModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatMenuModule, MatProgressBarModule, MatSelectModule, MatSnackBarModule, MatTableModule, MatTooltipModule,
    HasPermissionDirective],
  templateUrl: './data-explorer.component.html',
  styleUrls: ['./data-explorer.component.scss', './data-explorer.integracao.scss'],
})
export class DataExplorerComponent implements OnInit {
  private readonly api = inject(DataExplorerHttpService);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  readonly datasets = signal<DatasetExplorer[]>([]);
  readonly rapidas = signal<ConsultaRapida[]>([]);
  readonly salvas = signal<ConsultaSalva[]>([]);
  readonly resultado = signal<ResultadoExplorer | null>(null);
  readonly plano = signal<PlanoExplorer | null>(null);
  readonly valoresFiltro = signal<string[]>([]);
  readonly executando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly rapidaAtiva = signal<string | null>(null);
  readonly visao = signal<'TABELA' | 'BARRAS' | 'CARDS'>('TABELA');
  readonly agregacoes: Agregacao[] = ['SOMA', 'CONTAGEM', 'MEDIA', 'MINIMO', 'MAXIMO'];
  readonly agLabel: Record<string, string | undefined> = AGREGACAO_LABEL;
  readonly colunas = ['rotulo', 'valor', 'percentual'];
  readonly pergunta = new FormControl('', { nonNullable: true });

  readonly form = new FormGroup({
    dataset: new FormControl('EXPORTACOES', { nonNullable: true, validators: [Validators.required] }),
    dimensao: new FormControl('PAIS_DESTINO', { nonNullable: true, validators: [Validators.required] }),
    agregacao: new FormControl<Agregacao>('SOMA', { nonNullable: true }),
    campo: new FormControl<string>('VALOR', { nonNullable: true }),
    filtroDimensao: new FormControl('', { nonNullable: true }),
    filtroValor: new FormControl('', { nonNullable: true }),
    dataInicio: new FormControl<Date | null>(null),
    dataFim: new FormControl<Date | null>(null),
    limite: new FormControl<number>(20, { nonNullable: true, validators: [Validators.min(1), Validators.max(200)] }),
  });
  private readonly datasetAtual = toSignal(this.form.controls.dataset.valueChanges.pipe(startWith(this.form.controls.dataset.value)));
  readonly ds = computed(() => this.datasets().find((d) => d.codigo === this.datasetAtual()));
  readonly rotuloDimensao = computed(() => {
    const r = this.resultado();
    const d = this.datasets().find((x) => x.codigo === r?.consulta.dataset);
    return d?.dimensoes.find((o) => o.codigo === r?.consulta.dimensao)?.rotulo ?? 'Grupo';
  });

  ngOnInit(): void {
    this.api.catalogo().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (c) => { this.datasets.set(c.datasets); this.rapidas.set(c.rapidas); },
      error: (e: Error) => this.erro.set(e.message),
    });
    this.carregarSalvas();
    this.form.controls.dataset.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      const d = this.ds();
      if (!d) return;
      this.form.patchValue({ dimensao: d.dimensoes[0]?.codigo ?? '', campo: d.campos[0]?.codigo ?? '', filtroDimensao: '', filtroValor: '' },
        { emitEvent: false });
      this.valoresFiltro.set([]);
    });
    this.form.controls.agregacao.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((a) => {
      const c = this.form.controls.campo;
      if (a === 'CONTAGEM') c.clearValidators(); else c.setValidators([Validators.required]);
      c.updateValueAndValidity({ emitEvent: false });
    });
    this.form.controls.filtroDimensao.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((f) => this.carregarValores(f));
  }

  private carregarValores(dim: string): void {
    this.form.controls.filtroValor.setValue('', { emitEvent: false });
    if (!dim) { this.valoresFiltro.set([]); return; }
    this.api.valores(this.form.controls.dataset.value, dim).subscribe({ next: (v) => this.valoresFiltro.set(v), error: () => this.valoresFiltro.set([]) });
  }

  private carregarSalvas(): void {
    this.api.salvas().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (l) => this.salvas.set(l), error: () => this.salvas.set([]) });
  }

  private consulta(): ConsultaExplorer {
    const v = this.form.getRawValue();
    return {
      dataset: v.dataset, dimensao: v.dimensao, agregacao: v.agregacao, campo: v.agregacao === 'CONTAGEM' ? null : v.campo || null,
      filtroDimensao: v.filtroDimensao || null, filtroValor: v.filtroDimensao ? v.filtroValor || null : null,
      dataInicio: toIsoDate(v.dataInicio), dataFim: toIsoDate(v.dataFim), limite: Number(v.limite) || 20,
    };
  }

  private aplicar(c: ConsultaExplorer): void {
    this.form.controls.dataset.setValue(c.dataset);
    this.form.patchValue({
      dimensao: c.dimensao, agregacao: c.agregacao, campo: c.campo ?? '', filtroDimensao: c.filtroDimensao ?? '',
      dataInicio: parseIsoDate(c.dataInicio), dataFim: parseIsoDate(c.dataFim), limite: c.limite ?? 20,
    }, { emitEvent: false });
    if (c.filtroDimensao) {
      this.api.valores(c.dataset, c.filtroDimensao).subscribe({ next: (v) => this.valoresFiltro.set(v), error: () => undefined });
    }
    this.form.controls.filtroValor.setValue(c.filtroValor ?? '', { emitEvent: false });
  }

  executar(c: ConsultaExplorer = this.consulta()): void {
    if (c.filtroDimensao && !c.filtroValor) { this.snack.open('Selecione o valor do filtro.', 'OK', { duration: 3000 }); return; }
    this.executando.set(true);
    this.erro.set(null);
    this.api.executar(c).pipe(finalize(() => this.executando.set(false))).subscribe({
      next: (r) => { this.resultado.set(r); this.snack.open(`Consulta executada: ${r.itens.length} resultado(s)`, 'OK', { duration: 2500 }); },
      error: (e: Error) => { this.resultado.set(null); this.erro.set(e.message); },
    });
  }

  usarRapida(r: ConsultaRapida): void { this.rapidaAtiva.set(r.id); this.plano.set(null); this.aplicar(r.consulta); this.executar(r.consulta); }

  usarSalva(s: ConsultaSalva): void {
    try {
      const c = JSON.parse(s.queryJson) as ConsultaExplorer;
      this.rapidaAtiva.set(null);
      this.aplicar(c);
      this.executar(c);
    } catch {
      this.snack.open('Consulta salva inválida.', 'Fechar', { duration: 3000 });
    }
  }

  perguntar(): void {
    const p = this.pergunta.value.trim();
    if (p.length < 5) { this.snack.open('Escreva a pergunta com pelo menos 5 caracteres.', 'OK', { duration: 3000 }); return; }
    this.executando.set(true);
    this.api.planejar(p).pipe(finalize(() => this.executando.set(false))).subscribe({
      next: (pl) => { this.plano.set(pl); this.rapidaAtiva.set(null); this.aplicar(pl.consulta); this.executar(pl.consulta); },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 4000 }),
    });
  }

  salvar(): void {
    const r = this.resultado();
    if (!r) return;
    const nome = prompt('Nome da consulta:', r.descricao.slice(0, 80))?.trim();
    if (!nome) return;
    this.api.salvar(nome.slice(0, 120), r.consulta).subscribe({
      next: () => { this.snack.open('Consulta salva.', 'OK', { duration: 2500 }); this.carregarSalvas(); },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 4000 }),
    });
  }

  removerSalva(s: ConsultaSalva): void {
    if (!confirm(`Excluir a consulta "${s.name}"?`)) return;
    this.api.removerSalva(s.id).subscribe({ next: () => this.carregarSalvas(), error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 4000 }) });
  }

  exportar(tipo: 'csv' | 'pdf' | 'xlsx'): void {
    const r = this.resultado();
    if (!r) return;
    this.api.exportar(tipo, r.consulta).subscribe({
      next: (b) => baixarBlob(b, `data-explorer.${tipo}`),
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 4000 }),
    });
  }

  largura(v: number): number {
    const max = Math.max(...(this.resultado()?.itens.map((i) => Math.abs(i.valor)) ?? [0]));
    return max > 0 ? Math.max(1, (Math.abs(v) / max) * 100) : 0;
  }
}
