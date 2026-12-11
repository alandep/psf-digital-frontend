import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { debounceTime, finalize } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  CANAL_ICONE, CANAL_LABEL, CATEGORIA_NOTIF_LABEL, Notificacao, NotificacoesHttpService, NotificacoesKpis, PRIORIDADE_LABEL,
  tempoRelativo,
} from '../../../services/notificacoes/notificacoes-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';

const CLASSE_PRIORIDADE: Record<string, string> = {
  CRITICA: 'priority-critical', ALTA: 'priority-high', MEDIA: 'priority-medium', BAIXA: 'priority-low',
};

/** Central de Notificações integrada a /bff/notificacoes (leitura individual por usuário). Sem mock. */
@Component({
  selector: 'app-notificacoes-centro',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, MatButtonModule, MatButtonToggleModule, MatCardModule, MatChipsModule, MatFormFieldModule,
    MatIconModule, MatInputModule, MatProgressBarModule, MatSnackBarModule, MatTooltipModule, HasPermissionDirective],
  templateUrl: './notificacoes-centro.component.html',
  styleUrls: ['./notificacoes-centro.component.scss'],
})
export class NotificacoesCentroComponent implements OnInit {
  private readonly api = inject(NotificacoesHttpService);
  private readonly snack = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly itens = signal<Notificacao[]>([]);
  readonly kpis = signal<NotificacoesKpis | null>(null);
  readonly carregando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly canal = signal<string>('');
  readonly prioridade = signal<string>('');
  readonly status = signal<string>('TODAS');
  readonly busca = new FormControl('', { nonNullable: true });

  readonly canais = Object.keys(CANAL_LABEL);
  readonly prioridades = Object.keys(PRIORIDADE_LABEL);
  readonly canalLabel: Record<string, string | undefined> = CANAL_LABEL;
  readonly canalIcone: Record<string, string | undefined> = CANAL_ICONE;
  readonly prioridadeLabel: Record<string, string | undefined> = PRIORIDADE_LABEL;
  readonly categoriaLabel: Record<string, string | undefined> = CATEGORIA_NOTIF_LABEL;
  readonly tempo = tempoRelativo;

  ngOnInit(): void {
    this.busca.valueChanges.pipe(debounceTime(300), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar());
    this.carregar();
  }

  carregar(): void {
    this.carregando.set(true);
    this.erro.set(null);
    this.api.kpis().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (k) => this.kpis.set(k), error: () => undefined });
    this.api.listar({ q: this.busca.value, canal: this.canal(), prioridade: this.prioridade(), status: this.status() })
      .pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (l) => this.itens.set(l), error: (e: Error) => { this.itens.set([]); this.erro.set(e.message); } });
  }

  alternarCanal(c: string): void { this.canal.set(this.canal() === c ? '' : c); this.carregar(); }
  alternarPrioridade(p: string): void { this.prioridade.set(this.prioridade() === p ? '' : p); this.carregar(); }
  definirStatus(s: string): void { this.status.set(s); this.carregar(); }

  marcar(n: Notificacao, lida: boolean): void {
    this.api.marcar(n.id, lida).subscribe({
      next: () => { this.itens.set(this.itens().map((x) => (x.id === n.id ? { ...x, lida } : x))); this.atualizarKpis(); },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 4000 }),
    });
  }

  marcarTodas(): void {
    this.api.marcarTodas().subscribe({
      next: (r) => {
        this.snack.open(`${r.marcadas} notificação(ões) marcada(s) como lida(s)`, 'OK', { duration: 3000 });
        this.carregar();
      },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 4000 }),
    });
  }

  abrir(n: Notificacao): void {
    if (!n.lida) this.marcar(n, true);
    if (n.link && n.link.startsWith('/')) this.router.navigateByUrl(n.link);
  }

  classe(p: string): string { return CLASSE_PRIORIDADE[p] ?? ''; }

  private atualizarKpis(): void {
    this.api.kpis().subscribe({ next: (k) => this.kpis.set(k), error: () => undefined });
  }
}
