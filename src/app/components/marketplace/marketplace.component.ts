import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { debounceTime, finalize, merge } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  CATEGORIA_CONECTOR_LABEL, Conector, ESTADO_LABEL, MarketplaceHttpService, MarketplaceKpis,
} from '../../services/marketplace/marketplace-http.service';

const CLASSE: Record<string, string> = {
  ATIVO: 'status-active', CONFIGURAR: 'status-available', EM_BREVE: 'status-coming-soon', ERRO: 'status-maintenance',
};

/**
 * Marketplace de conectores integrado a /bff/marketplace. Conectores nativos funcionam hoje (estado lido das
 * integrações do Tenant); parceiros aparecem como "Em breve" com registro de interesse. Sem mock.
 */
@Component({
  selector: 'app-marketplace',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, MatButtonModule, MatCardModule, MatChipsModule, MatFormFieldModule, MatIconModule, MatInputModule,
    MatProgressBarModule, MatSelectModule, MatSnackBarModule, MatTooltipModule],
  templateUrl: './marketplace.component.html',
  styleUrls: ['./marketplace.component.scss', './marketplace.integracao.scss'],
})
export class MarketplaceComponent implements OnInit {
  private readonly api = inject(MarketplaceHttpService);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  readonly conectores = signal<Conector[]>([]);
  readonly destaques = computed(() => this.conectores().filter((c) => c.recomendado).slice(0, 3));
  readonly kpis = signal<MarketplaceKpis | null>(null);
  readonly carregando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly categoria = signal('');
  readonly busca = new FormControl('', { nonNullable: true });
  readonly estado = new FormControl('', { nonNullable: true });
  readonly ordem = new FormControl('', { nonNullable: true });
  readonly estados = Object.keys(ESTADO_LABEL);
  readonly categorias = Object.keys(CATEGORIA_CONECTOR_LABEL);
  readonly estadoLabel: Record<string, string | undefined> = ESTADO_LABEL;
  readonly categoriaLabel: Record<string, string | undefined> = CATEGORIA_CONECTOR_LABEL;
  readonly estrelas = [1, 2, 3, 4, 5];

  ngOnInit(): void {
    merge(this.busca.valueChanges.pipe(debounceTime(300)), this.estado.valueChanges, this.ordem.valueChanges)
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar());
    this.carregar();
  }

  carregar(): void {
    this.carregando.set(true);
    this.erro.set(null);
    this.api.kpis().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (k) => this.kpis.set(k), error: () => undefined });
    this.api.conectores({ q: this.busca.value, categoria: this.categoria(), estado: this.estado.value, ordem: this.ordem.value })
      .pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (l) => this.conectores.set(l), error: (e: Error) => { this.conectores.set([]); this.erro.set(e.message); } });
  }

  alternarCategoria(c: string): void { this.categoria.set(this.categoria() === c ? '' : c); this.carregar(); }

  configurar(c: Conector): void { if (c.rota) this.router.navigateByUrl(c.rota); }

  avaliar(c: Conector, nota: number): void {
    if (c.tipo !== 'NATIVO') return;
    this.api.avaliar(c.codigo, nota).subscribe({
      next: () => { this.snack.open(`Avaliação de ${c.nome} registrada.`, 'OK', { duration: 2500 }); this.carregar(); },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 4000 }),
    });
  }

  alternarInteresse(c: Conector): void {
    this.api.interesse(c.codigo, !c.interesse).subscribe({
      next: () => {
        this.conectores.set(this.conectores().map((x) => (x.codigo === c.codigo ? { ...x, interesse: !c.interesse } : x)));
        this.snack.open(c.interesse ? 'Interesse removido.' : 'Interesse registrado. Avisaremos quando o conector for lançado.', 'OK', { duration: 3500 });
      },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 4000 }),
    });
  }

  classe(e: string): string { return CLASSE[e] ?? ''; }
}
