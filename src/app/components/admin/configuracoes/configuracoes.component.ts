import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { finalize } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDividerModule } from '@angular/material/divider';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';

import { CategoriaConfig, ConfiguracoesHttpService, ItemConfig } from '../../../services/admin/configuracoes-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';

/** Configurações do Sistema integradas a /bff/admin/configuracoes (catálogo fechado; cada item é aplicado). Sem mock. */
@Component({
  selector: 'app-configuracoes',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, ReactiveFormsModule, MatButtonModule, MatCardModule, MatDividerModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatProgressBarModule, MatSelectModule, MatSlideToggleModule, MatSnackBarModule, HasPermissionDirective],
  templateUrl: './configuracoes.component.html',
  styleUrls: ['./configuracoes.component.scss', './configuracoes.integracao.scss'],
})
export class ConfiguracoesComponent implements OnInit {
  private readonly api = inject(ConfiguracoesHttpService);
  private readonly snack = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly categorias = signal<CategoriaConfig[]>([]);
  readonly selecionada = signal('GERAL');
  readonly grupo = computed(() => this.categorias().find((c) => c.codigo === this.selecionada()) ?? null);
  readonly carregando = signal(false);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly alteradas = signal(0);
  form = new FormGroup<Record<string, FormControl>>({});
  private originais: Record<string, string> = {};

  ngOnInit(): void {
    this.carregando.set(true);
    this.api.listar().pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (c) => this.montar(c),
      error: (e: Error) => this.erro.set(e.message),
    });
  }

  private montar(c: CategoriaConfig[]): void {
    this.categorias.set(c);
    const controles: Record<string, FormControl> = {};
    this.originais = {};
    for (const i of c.flatMap((x) => x.itens).filter((x) => x.tipo !== 'INFO')) {
      this.originais[this.k(i.chave)] = i.valor;
      controles[this.k(i.chave)] = new FormControl(this.paraControle(i), this.validadores(i));
    }
    this.form = new FormGroup(controles);
    this.form.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => this.alteradas.set(Object.keys(this.diferencas()).length));
    this.alteradas.set(0);
  }

  private paraControle(i: ItemConfig): unknown {
    return i.tipo === 'BOOLEANO' ? i.valor === 'true' : i.tipo === 'INTEIRO' ? Number(i.valor) : i.valor;
  }

  private validadores(i: ItemConfig) {
    return i.tipo === 'INTEIRO' ? [Validators.required, Validators.min(i.minimo ?? 0), Validators.max(i.maximo ?? 100000)] : [];
  }

  private diferencas(): Record<string, string> {
    const d: Record<string, string> = {};
    for (const [k, c] of Object.entries(this.form.controls)) {
      const v = String(c.value);
      if (v !== this.originais[k]) d[k.replace('__', '.')] = v;
    }
    return d;
  }

  descartar(): void { this.montar(this.categorias()); }

  salvar(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid) return;
    const d = this.diferencas();
    if (!Object.keys(d).length) return;
    this.salvando.set(true);
    this.erro.set(null);
    this.api.salvar(d).pipe(finalize(() => this.salvando.set(false))).subscribe({
      next: (c) => { this.montar(c); this.snack.open('Configurações salvas.', 'OK', { duration: 3000 }); },
      error: (e: Error & { errors?: { field?: string; message?: string }[] }) => {
        for (const it of e.errors ?? []) { const c = it.field ? this.form.controls[this.k(it.field)] : null; if (c) { c.setErrors({ servidor: it.message }); c.markAsTouched(); } }
        this.erro.set(e.message);
      },
    });
  }

  restaurar(chave: string): void {
    this.api.restaurar(chave).subscribe({
      next: (c) => { this.montar(c); this.snack.open('Valor padrão restaurado.', 'OK', { duration: 3000 }); },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 4000 }),
    });
  }

  ir(rota: string): void { this.router.navigateByUrl(rota); }

  /** Nome do controle (o ponto da chave seria interpretado como caminho pelo FormGroup). */
  k(chave: string): string { return chave.replace('.', '__'); }
}
