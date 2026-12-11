import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, ViewChild, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Subject, debounceTime } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import { ConstrutorHttpService, mensagemErroConstrutor } from '../../../services/construtor/construtor-http.service';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { CampoTela, FonteReferencia, RegistroTela, TelaGerada } from '../../../../types/telas-geradas';
import { FormularioDinamicoComponent } from '../shared/formulario-dinamico.component';

/** Tela gerada em uso: listagem dos registros do Tenant com busca, novo/editar/excluir e CSV no servidor. */
@Component({
  selector: 'app-tela-gerada',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, RouterLink, MatButtonModule, MatCardModule, MatFormFieldModule, MatIconModule, MatInputModule,
    MatPaginatorModule, MatProgressBarModule, MatSnackBarModule, MatTableModule, MatTooltipModule, HasPermissionDirective,
    FormularioDinamicoComponent],
  template: `
    <div class="tg">
      @if (carregando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
      @if (tela(); as t) {
        <div class="hero">
          <div><h1><mat-icon>{{ t.icone }}</mat-icon> {{ t.nome }}</h1>@if (t.descricao) { <p>{{ t.descricao }}</p> }</div>
          <div class="acoes">
            <a mat-stroked-button class="claro" [routerLink]="['/home-logged/construtor/nova-tela']" [queryParams]="{ id: t.id }" *appHasPermission="'construtor/minhas-telas:edit'"><mat-icon>edit</mat-icon> Editar tela</a>
            <button mat-stroked-button class="claro" *appHasPermission="'construtor/minhas-telas:export'" (click)="exportar()"><mat-icon>download</mat-icon> CSV</button>
            @if (t.status === 'PUBLICADA') { <button mat-raised-button (click)="novo()"><mat-icon>add</mat-icon> Novo registro</button> }
          </div>
        </div>
        @if (t.status !== 'PUBLICADA') { <div class="aviso"><mat-icon>info</mat-icon>Esta tela está em {{ t.status === 'RASCUNHO' ? 'rascunho' : 'arquivo' }}. Publique para registrar dados.</div> }
        @if (erro(); as e) { <div class="page-error" role="alert"><mat-icon>error_outline</mat-icon>{{ e }}</div> }

        @if (formAberto()) {
          <mat-card class="form-card">
            <h3>{{ editandoRegistro() ? 'Editar registro' : 'Novo registro' }}</h3>
            <app-formulario-dinamico #form [definicao]="t.definicao" [valores]="editandoRegistro()?.dados ?? null"></app-formulario-dinamico>
            <div class="form-acoes">
              <button mat-button (click)="fechar()">Cancelar</button>
              <button mat-flat-button color="primary" [disabled]="salvando()" (click)="salvar()"><mat-icon>save</mat-icon> Salvar</button>
            </div>
          </mat-card>
        }

        <mat-card class="lista">
          <div class="lista-head">
            <mat-form-field appearance="outline" class="busca"><mat-label>Buscar</mat-label>
              <input matInput [ngModel]="busca()" (ngModelChange)="buscar($event)"><mat-icon matPrefix>search</mat-icon></mat-form-field>
            <span class="muted">{{ total() }} registro(s)</span>
          </div>
          <div class="table-wrap">
            <table mat-table [dataSource]="registros()">
              @for (c of colunas(); track c.chave) {
                <ng-container [matColumnDef]="c.chave">
                  <th mat-header-cell *matHeaderCellDef>{{ c.rotulo }}</th>
                  <td mat-cell *matCellDef="let r">{{ exibir(c, r.dados[c.chave]) }}</td>
                </ng-container>
              }
              <ng-container matColumnDef="_criado"><th mat-header-cell *matHeaderCellDef>Criado em</th>
                <td mat-cell *matCellDef="let r">{{ r.createdAt | date: 'dd/MM/yyyy HH:mm' }}</td></ng-container>
              <ng-container matColumnDef="_acoes"><th mat-header-cell *matHeaderCellDef></th>
                <td mat-cell *matCellDef="let r">
                  @if (t.status === 'PUBLICADA') { <button mat-icon-button matTooltip="Editar" (click)="editar(r)"><mat-icon>edit</mat-icon></button> }
                  <button mat-icon-button matTooltip="Excluir" (click)="excluir(r)"><mat-icon>delete</mat-icon></button>
                </td></ng-container>
              <tr mat-header-row *matHeaderRowDef="nomesColunas()"></tr>
              <tr mat-row *matRowDef="let r; columns: nomesColunas()"></tr>
            </table>
            @if (!carregando() && registros().length === 0) { <p class="vazio">Nenhum registro.</p> }
          </div>
          <mat-paginator [length]="total()" [pageIndex]="page()" [pageSize]="20" [pageSizeOptions]="[20, 50, 100]" (page)="paginar($event)"></mat-paginator>
        </mat-card>
      }
    </div>`,
  styles: [`
    .tg { padding: 24px; max-width: 1500px; margin: 0 auto; }
    .hero { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 12px; background: linear-gradient(135deg, #1565c0, #1e88e5);
      color: #fff; border-radius: 16px; padding: 22px 26px; margin-bottom: 16px; h1 { display: flex; align-items: center; gap: 8px; margin: 0; font-size: 24px; } p { margin: 6px 0 0; opacity: .9; }
      .acoes { display: flex; gap: 8px; flex-wrap: wrap; } .claro { color: #fff; border-color: rgba(255,255,255,.7); } }
    .aviso { display: flex; gap: 8px; align-items: center; background: #fff8e1; color: #6d4c00; padding: 10px 14px; border-radius: 8px; margin-bottom: 12px; }
    .page-error { display: flex; gap: 8px; align-items: center; background: #ffebee; color: #b71c1c; padding: 10px 14px; border-radius: 8px; margin-bottom: 12px; }
    .form-card { padding: 16px 20px; margin-bottom: 16px; border-left: 4px solid #1565c0; h3 { margin-top: 0; } }
    .form-acoes { display: flex; justify-content: flex-end; gap: 8px; }
    .lista { padding: 12px 16px; } .lista-head { display: flex; align-items: baseline; gap: 16px; .busca { flex: 1; max-width: 420px; } }
    .muted { color: #757575; font-size: 13px; } .table-wrap { overflow-x: auto; } .vazio { text-align: center; color: #9e9e9e; padding: 24px; }
  `],
})
export class TelaGeradaComponent implements OnInit {
  private readonly svc = inject(ConstrutorHttpService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);
  @ViewChild('form') form?: FormularioDinamicoComponent;

  readonly tela = signal<TelaGerada | null>(null);
  readonly colunas = signal<CampoTela[]>([]);
  readonly nomesColunas = signal<string[]>([]);
  readonly registros = signal<RegistroTela[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly busca = signal('');
  readonly carregando = signal(true);
  readonly salvando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly formAberto = signal(false);
  readonly editandoRegistro = signal<RegistroTela | null>(null);
  private readonly rotulosRef = signal<Partial<Record<FonteReferencia, Map<string, string>>>>({});
  private readonly busca$ = new Subject<void>();
  private id = '';

  ngOnInit(): void {
    this.id = this.route.snapshot.paramMap.get('id') ?? '';
    this.busca$.pipe(debounceTime(350), takeUntilDestroyed(this.destroyRef)).subscribe(() => { this.page.set(0); this.carregar(); });
    this.svc.obter(this.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (t) => {
        this.tela.set(t);
        const cols = t.definicao.colunas.map((k) => t.definicao.campos.find((c) => c.chave === k)).filter((c): c is CampoTela => !!c);
        this.colunas.set(cols);
        this.nomesColunas.set([...cols.map((c) => c.chave), '_criado', '_acoes']);
        for (const c of cols) if (c.tipo === 'REFERENCIA' && c.fonte) this.carregarRotulos(c.fonte);
        this.carregar();
      },
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroConstrutor(e)); },
    });
  }

  private carregarRotulos(f: FonteReferencia): void {
    this.svc.referencias(f).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l: RefOption[]) => this.rotulosRef.set({ ...this.rotulosRef(), [f]: new Map(l.map((o) => [o.value, o.nome])) }),
      error: () => undefined,
    });
  }

  carregar(): void {
    this.carregando.set(true);
    this.svc.registros(this.id, this.busca(), this.page(), this.size()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (p) => { this.registros.set(p.items); this.total.set(p.total); this.carregando.set(false); },
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroConstrutor(e)); },
    });
  }

  buscar(v: string): void { this.busca.set(v); this.busca$.next(); }
  paginar(e: PageEvent): void { this.page.set(e.pageIndex); this.size.set(e.pageSize); this.carregar(); }
  novo(): void { this.editandoRegistro.set(null); this.formAberto.set(true); this.erro.set(null); }
  editar(r: RegistroTela): void { this.editandoRegistro.set(r); this.formAberto.set(false); queueMicrotask(() => this.formAberto.set(true)); }
  fechar(): void { this.formAberto.set(false); this.editandoRegistro.set(null); }

  salvar(): void {
    const f = this.form;
    if (!f) return;
    f.form.markAllAsTouched();
    if (f.form.invalid) return;
    const dados = f.valor();
    const r = this.editandoRegistro();
    this.salvando.set(true);
    const obs = r ? this.svc.atualizarRegistro(this.id, r.id, dados, r.version) : this.svc.criarRegistro(this.id, dados);
    obs.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.salvando.set(false); this.snack.open('Registro salvo.', 'OK', { duration: 2500 }); this.fechar(); this.carregar(); },
      error: (e: Error & { errors?: { field?: string; message?: string }[] }) => {
        this.salvando.set(false);
        f.aplicarErros(e.errors ?? []);
        this.erro.set(mensagemErroConstrutor(e));
      },
    });
  }

  excluir(r: RegistroTela): void {
    if (!confirm('Excluir este registro?')) return;
    this.svc.removerRegistro(this.id, r.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.carregar(), error: (e) => this.erro.set(mensagemErroConstrutor(e)),
    });
  }

  exportar(): void {
    this.svc.csv(this.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (b) => baixarBlob(b, `${this.tela()?.nome ?? 'registros'}.csv`), error: (e) => this.erro.set(mensagemErroConstrutor(e)),
    });
  }

  exibir(c: CampoTela, v: unknown): string {
    if (v === null || v === undefined || v === '') return '—';
    const s = String(v);
    switch (c.tipo) {
      case 'DATA': return s.split('-').reverse().join('/');
      case 'BOOLEANO': return v === true || s === 'true' ? 'Sim' : 'Não';
      case 'MOEDA': return Number(s).toLocaleString('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
      case 'CPF': return s.replace(/^(\d{3})(\d{3})(\d{3})(\d{2})$/, '$1.$2.$3-$4');
      case 'CNPJ': return s.replace(/^(\d{2})(\d{3})(\d{3})(\d{4})(\d{2})$/, '$1.$2.$3/$4-$5');
      case 'CPF_CNPJ': return s.length === 11 ? s.replace(/^(\d{3})(\d{3})(\d{3})(\d{2})$/, '$1.$2.$3-$4') : s.replace(/^(\d{2})(\d{3})(\d{3})(\d{4})(\d{2})$/, '$1.$2.$3/$4-$5');
      case 'NCM': return s.replace(/^(\d{4})(\d{2})(\d{2})$/, '$1.$2.$3');
      case 'REFERENCIA': return (c.fonte && this.rotulosRef()[c.fonte]?.get(s)) ?? s;
      default: return s;
    }
  }
}
