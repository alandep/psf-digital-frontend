import { Component, OnInit, OnDestroy, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Subject, takeUntil } from 'rxjs';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatChipsModule } from '@angular/material/chips';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatSnackBarModule, MatSnackBar } from '@angular/material/snack-bar';
import { MatDialogModule, MatDialog } from '@angular/material/dialog';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { AccessProfile, ModuleCatalog, ProfileMetrics } from '../../../../types/perfil-acesso';
import { CATALOGO_TELAS } from '../../../../services/catalogo-telas';
import { PerfisAcessoHttpService, PerfilPainel } from '../../../services/admin/perfis-acesso-http.service';
import { PerfilPermissoesDialogComponent } from './perfil-permissoes-dialog/perfil-permissoes-dialog.component';
import { ConfirmarAcaoDialogComponent, ConfirmDialogData } from '../usuarios/confirmar-acao-dialog/confirmar-acao-dialog.component';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { AuthProfileService } from '../../../../services/authProfileService';

/** Perfis de Acesso integrados ao backend: perfis de sistema (papéis fixos) e personalizados por Tenant. */
@Component({
  selector: 'app-perfis-acesso',
  standalone: true,
  imports: [
    CommonModule, MatCardModule, MatButtonModule, MatIconModule, MatChipsModule, MatTooltipModule, MatSnackBarModule,
    MatDialogModule, MatProgressBarModule, HasPermissionDirective
  ],
  templateUrl: './perfis-acesso.component.html',
  styleUrls: ['./perfis-acesso.component.scss']
})
export class PerfisAcessoComponent implements OnInit, OnDestroy {
  private service = inject(PerfisAcessoHttpService);
  private auth = inject(AuthProfileService);
  private snackBar = inject(MatSnackBar);
  private dialog = inject(MatDialog);
  private destroy$ = new Subject<void>();

  profiles: PerfilPainel[] = [];
  metrics: ProfileMetrics | null = null;
  catalog: ModuleCatalog[] = CATALOGO_TELAS;
  totalTelas = CATALOGO_TELAS.reduce((sum, m) => sum + m.screens.length, 0);
  isLoading = false;
  erro: string | null = null;

  get podeCriar(): boolean { return this.auth.can('admin/perfis-acesso', 'create'); }
  get podeEditar(): boolean { return this.auth.can('admin/perfis-acesso', 'edit'); }
  get podeExcluir(): boolean { return this.auth.can('admin/perfis-acesso', 'delete'); }

  ngOnInit(): void { this.load(); }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  load(): void {
    this.isLoading = true;
    this.erro = null;
    this.service.painel().pipe(takeUntil(this.destroy$)).subscribe({
      next: (d) => {
        this.profiles = d.perfis;
        this.metrics = d.metricas;
        this.isLoading = false;
      },
      error: (e: Error) => {
        this.erro = e.message;
        this.isLoading = false;
      }
    });
  }

  telasLiberadas(profile: PerfilPainel): number {
    return profile.telasLiberadas;
  }

  novoPerfil(): void {
    this.abrir(null, false);
  }

  editarPerfil(profile: PerfilPainel): void {
    this.abrir(profile, profile.system || !this.podeEditar);
  }

  duplicarPerfil(profile: PerfilPainel): void {
    const copia: AccessProfile = {
      ...profile, id: '', name: this.nomeCopia(profile.name), system: false, usersCount: 0,
      permissions: profile.permissions.map((p) => ({ screenId: p.screenId, actions: [...p.actions] }))
    };
    this.service.criar(copia).pipe(takeUntil(this.destroy$)).subscribe({
      next: () => {
        this.snackBar.open('Perfil duplicado com sucesso!', 'OK', { duration: 3000 });
        this.load();
      },
      error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
    });
  }

  excluirPerfil(profile: PerfilPainel): void {
    if (profile.system) {
      this.snackBar.open('Perfis do sistema não podem ser excluídos', 'Fechar', { duration: 3000 });
      return;
    }
    if (profile.usersCount > 0) {
      this.snackBar.open(`Perfil em uso por ${profile.usersCount} usuário(s). Atribua outro perfil a eles em Equipe antes de excluir.`,
        'Fechar', { duration: 6000 });
      return;
    }
    const data: ConfirmDialogData = {
      title: 'Excluir perfil',
      message: `Tem certeza que deseja excluir o perfil "${profile.name}"? Esta ação não pode ser desfeita.`,
      icon: 'delete', iconColor: '#f44336', confirmText: 'Excluir', confirmColor: 'warn'
    };
    this.dialog.open(ConfirmarAcaoDialogComponent, { width: '420px', autoFocus: false, data }).afterClosed()
      .pipe(takeUntil(this.destroy$)).subscribe((ok: boolean) => {
        if (!ok) { return; }
        this.service.excluir(profile.id).pipe(takeUntil(this.destroy$)).subscribe({
          next: () => {
            this.snackBar.open('Perfil excluído com sucesso!', 'OK', { duration: 3000 });
            this.load();
          },
          error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
        });
      });
  }

  private abrir(profile: PerfilPainel | null, somenteLeitura: boolean): void {
    const ref = this.dialog.open(PerfilPermissoesDialogComponent, {
      width: '1100px', maxWidth: '96vw', maxHeight: '92vh', autoFocus: false, panelClass: 'perfil-permissoes-dialog-panel',
      data: {
        profile, catalog: this.catalog, somenteLeitura,
        salvar: (p: AccessProfile) => profile ? this.service.atualizar(profile.id, p) : this.service.criar(p)
      }
    });
    ref.afterClosed().pipe(takeUntil(this.destroy$)).subscribe((salvo: AccessProfile | undefined) => {
      if (!salvo) { return; }
      this.snackBar.open(profile ? 'Perfil atualizado com sucesso!' : 'Perfil criado com sucesso!', 'OK', { duration: 3000 });
      this.load();
    });
  }

  private nomeCopia(nome: string): string {
    const usados = new Set(this.profiles.map((p) => p.name.toLowerCase()));
    let n = `${nome} (cópia)`;
    for (let i = 2; usados.has(n.toLowerCase()); i++) { n = `${nome} (cópia ${i})`; }
    return n.length > 80 ? n.slice(0, 80) : n;
  }
}
