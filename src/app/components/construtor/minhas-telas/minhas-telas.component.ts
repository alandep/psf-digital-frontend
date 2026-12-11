import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import { ConstrutorHttpService, mensagemErroConstrutor } from '../../../services/construtor/construtor-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { STATUS_TELA_LABEL, StatusTela, TelaGerada } from '../../../../types/telas-geradas';

/** Minhas Telas: telas geradas do Tenant com abrir, editar, publicar/arquivar e excluir. Sem mocks. */
@Component({
  selector: 'app-minhas-telas',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, RouterLink, MatButtonModule, MatCardModule, MatFormFieldModule, MatIconModule, MatInputModule,
    MatMenuModule, MatProgressBarModule, MatSnackBarModule, MatTableModule, MatTooltipModule, HasPermissionDirective],
  template: `
    <div class="mt">
      @if (carregando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
      <div class="hero">
        <div><h1><mat-icon>web</mat-icon> Minhas Telas</h1><p>Telas criadas pela sua empresa no Construtor de Telas</p></div>
        <a mat-raised-button routerLink="/home-logged/construtor/nova-tela" *appHasPermission="'construtor/nova-tela:create'"><mat-icon>add</mat-icon> Nova tela</a>
      </div>
      @if (erro(); as e) { <div class="page-error" role="alert"><mat-icon>error_outline</mat-icon>{{ e }}</div> }
      <div class="kpis">
        <mat-card><b>{{ telas().length }}</b><span>Telas</span></mat-card>
        <mat-card><b>{{ publicadas() }}</b><span>Publicadas</span></mat-card>
        <mat-card><b>{{ registros() }}</b><span>Registros</span></mat-card>
      </div>
      <mat-card class="lista">
        <mat-form-field appearance="outline" class="busca"><mat-label>Buscar</mat-label>
          <input matInput [ngModel]="busca()" (ngModelChange)="busca.set($event)"><mat-icon matPrefix>search</mat-icon></mat-form-field>
        <table mat-table [dataSource]="filtradas()">
          <ng-container matColumnDef="nome"><th mat-header-cell *matHeaderCellDef>Tela</th>
            <td mat-cell *matCellDef="let t"><div class="nome"><mat-icon>{{ t.icone }}</mat-icon><div><b>{{ t.nome }}</b><div class="muted">{{ t.descricao }}</div></div></div></td></ng-container>
          <ng-container matColumnDef="status"><th mat-header-cell *matHeaderCellDef>Status</th>
            <td mat-cell *matCellDef="let t"><span class="st" [class]="t.status">{{ statusLabel(t.status) }}</span></td></ng-container>
          <ng-container matColumnDef="campos"><th mat-header-cell *matHeaderCellDef>Campos</th><td mat-cell *matCellDef="let t">{{ t.definicao.campos.length }}</td></ng-container>
          <ng-container matColumnDef="registros"><th mat-header-cell *matHeaderCellDef>Registros</th><td mat-cell *matCellDef="let t">{{ t.totalRegistros }}</td></ng-container>
          <ng-container matColumnDef="origem"><th mat-header-cell *matHeaderCellDef>Origem</th>
            <td mat-cell *matCellDef="let t">{{ t.origem === 'IA' ? 'IA' : t.origem === 'MODELO' ? 'Modelo' : 'Manual' }}</td></ng-container>
          <ng-container matColumnDef="atualizado"><th mat-header-cell *matHeaderCellDef>Atualizada</th><td mat-cell *matCellDef="let t">{{ t.updatedAt | date: 'dd/MM/yyyy' }}</td></ng-container>
          <ng-container matColumnDef="acoes"><th mat-header-cell *matHeaderCellDef></th>
            <td mat-cell *matCellDef="let t">
              <button mat-icon-button matTooltip="Abrir" (click)="abrir(t)"><mat-icon>open_in_new</mat-icon></button>
              <button mat-icon-button [matMenuTriggerFor]="m" aria-label="Mais ações"><mat-icon>more_vert</mat-icon></button>
              <mat-menu #m="matMenu">
                <button mat-menu-item (click)="editar(t)"><mat-icon>edit</mat-icon> Editar</button>
                @if (t.status !== 'PUBLICADA') { <button mat-menu-item (click)="status(t, 'PUBLICADA')"><mat-icon>publish</mat-icon> Publicar</button> }
                @if (t.status !== 'ARQUIVADA') { <button mat-menu-item (click)="status(t, 'ARQUIVADA')"><mat-icon>archive</mat-icon> Arquivar</button> }
                <button mat-menu-item (click)="excluir(t)"><mat-icon>delete</mat-icon> Excluir</button>
              </mat-menu>
            </td></ng-container>
          <tr mat-header-row *matHeaderRowDef="colunas"></tr>
          <tr mat-row *matRowDef="let t; columns: colunas" class="row" (dblclick)="abrir(t)"></tr>
        </table>
        @if (!carregando() && telas().length === 0) {
          <div class="vazio"><mat-icon>auto_awesome_mosaic</mat-icon><p>Nenhuma tela ainda. Crie a primeira com o console de IA ou a partir de um modelo.</p>
            <a mat-flat-button color="primary" routerLink="/home-logged/construtor/templates">Ver modelos</a></div>
        }
      </mat-card>
    </div>`,
  styles: [`
    .mt { padding: 24px; max-width: 1400px; margin: 0 auto; }
    .hero { display: flex; justify-content: space-between; align-items: center; background: linear-gradient(135deg, #1565c0, #1e88e5); color: #fff;
      border-radius: 16px; padding: 22px 26px; margin-bottom: 16px; h1 { display: flex; gap: 8px; align-items: center; margin: 0; } p { margin: 6px 0 0; opacity: .9; } }
    .page-error { display: flex; gap: 8px; align-items: center; background: #ffebee; color: #b71c1c; padding: 10px 14px; border-radius: 8px; margin-bottom: 12px; }
    .kpis { display: grid; grid-template-columns: repeat(3, 1fr); gap: 16px; margin-bottom: 16px;
      mat-card { padding: 16px; display: flex; flex-direction: column; b { font-size: 26px; } span { color: #757575; } } }
    .lista { padding: 12px 16px; } .busca { width: 100%; max-width: 420px; }
    .nome { display: flex; gap: 10px; align-items: center; mat-icon { color: #1565c0; } } .muted { color: #757575; font-size: 12px; }
    .st { border-radius: 12px; padding: 2px 10px; font-size: 12px; background: #eceff1; &.PUBLICADA { background: #e8f5e9; color: #1b5e20; } &.RASCUNHO { background: #fff8e1; color: #6d4c00; } }
    .row { cursor: pointer; } .vazio { text-align: center; color: #757575; padding: 32px; mat-icon { font-size: 48px; width: 48px; height: 48px; color: #bdbdbd; } }
  `],
})
export class MinhasTelasComponent implements OnInit {
  private readonly svc = inject(ConstrutorHttpService);
  private readonly router = inject(Router);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  readonly colunas = ['nome', 'status', 'campos', 'registros', 'origem', 'atualizado', 'acoes'];
  readonly telas = signal<TelaGerada[]>([]);
  readonly busca = signal('');
  readonly carregando = signal(true);
  readonly erro = signal<string | null>(null);
  readonly filtradas = computed(() => {
    const q = this.busca().trim().toLowerCase();
    return q ? this.telas().filter((t) => `${t.nome} ${t.descricao ?? ''}`.toLowerCase().includes(q)) : this.telas();
  });
  readonly publicadas = computed(() => this.telas().filter((t) => t.status === 'PUBLICADA').length);
  readonly registros = computed(() => this.telas().reduce((a, t) => a + t.totalRegistros, 0));

  ngOnInit(): void { this.carregar(); }

  carregar(): void {
    this.carregando.set(true);
    this.svc.listar().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.telas.set(l); this.carregando.set(false); this.erro.set(null); },
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroConstrutor(e)); },
    });
  }

  abrir(t: TelaGerada): void { this.router.navigate(['/home-logged/construtor/tela', t.id]); }
  editar(t: TelaGerada): void { this.router.navigate(['/home-logged/construtor/nova-tela'], { queryParams: { id: t.id } }); }

  status(t: TelaGerada, s: StatusTela): void {
    this.svc.atualizar(t.id, {
      nome: t.nome, descricao: t.descricao ?? null, icone: t.icone, status: s, origem: t.origem,
      campos: t.definicao.campos, colunas: t.definicao.colunas, version: t.version,
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.snack.open(`Tela ${STATUS_TELA_LABEL[s].toLowerCase()}.`, 'OK', { duration: 2500 }); this.carregar(); },
      error: (e) => this.erro.set(mensagemErroConstrutor(e)),
    });
  }

  excluir(t: TelaGerada): void {
    if (!confirm(`Excluir a tela "${t.nome}" e seus ${t.totalRegistros} registro(s)? Esta ação não pode ser desfeita.`)) return;
    this.svc.remover(t.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.snack.open('Tela excluída.', 'OK', { duration: 2500 }); this.carregar(); },
      error: (e) => this.erro.set(mensagemErroConstrutor(e)),
    });
  }

  statusLabel(s: StatusTela): string { return STATUS_TELA_LABEL[s]; }
}
