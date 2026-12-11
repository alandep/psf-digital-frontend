import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatSelectModule } from '@angular/material/select';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { ConvidarDialogComponent, ConvidarData } from './convidar-dialog/convidar-dialog.component';
import { ConfirmarAcaoDialogComponent, ConfirmDialogData } from '../usuarios/confirmar-acao-dialog/confirmar-acao-dialog.component';
import { AdminUsuarioHttpService } from '../../../services/admin-usuario/admin-usuario-http.service';
import { OpcaoPerfil, PerfisAcessoHttpService } from '../../../services/admin/perfis-acesso-http.service';
import { AuthProfileService } from '../../../../services/authProfileService';
import { AdminUser } from '../../../../types/admin-usuarios';

const STATUS: Record<string, { label: string; color: string; bg: string }> = {
  ATIVO: { label: 'Ativo', color: '#2e7d32', bg: '#e8f5e9' },
  PENDENTE: { label: 'Convite pendente', color: '#ef6c00', bg: '#fff3e0' },
  INATIVO: { label: 'Inativo', color: '#616161', bg: '#f5f5f5' },
  BLOQUEADO: { label: 'Bloqueado', color: '#c62828', bg: '#ffebee' }
};

/** Usuários da Equipe sobre /bff/admin/usuarios (convite, troca de perfil, reenvio e remoção). Sem mock. */
@Component({
  selector: 'app-equipe',
  standalone: true,
  imports: [
    CommonModule, FormsModule, MatCardModule, MatButtonModule, MatIconModule, MatTableModule, MatTooltipModule,
    MatSelectModule, MatFormFieldModule, MatInputModule, MatProgressBarModule, MatSnackBarModule, MatDialogModule
  ],
  templateUrl: './equipe.component.html',
  styleUrls: ['./equipe.component.scss']
})
export class EquipeComponent implements OnInit {
  private snackBar = inject(MatSnackBar);
  private dialog = inject(MatDialog);
  private usuarios = inject(AdminUsuarioHttpService);
  private perfisHttp = inject(PerfisAcessoHttpService);
  private auth = inject(AuthProfileService);

  cols = ['nome', 'email', 'perfil', 'status', 'actions'];
  members: AdminUser[] = [];
  perfis: OpcaoPerfil[] = [];
  busca = '';
  loading = false;
  erro: string | null = null;
  salvando = new Set<string>();

  get podeConvidar(): boolean { return this.auth.can('admin/usuarios', 'create'); }
  get podeEditar(): boolean { return this.auth.can('admin/usuarios', 'edit'); }
  get podeRemover(): boolean { return this.auth.can('admin/usuarios', 'delete'); }
  get meuId(): string | undefined { return this.auth.currentAccess?.userId; }

  /** Franquia de usuários do plano (limit.users; null = ilimitado). */
  get limite(): number | null {
    const v = this.auth.currentAccess?.limits?.['limit.users'];
    return v === undefined || v === null ? null : Number(v);
  }
  get ocupados(): number { return this.members.filter((m) => m.status === 'ATIVO' || m.status === 'PENDENTE').length; }
  get franquia(): string {
    return this.limite === null ? 'Usuários ilimitados — sem custo por usuário adicional'
      : `${this.ocupados} de ${this.limite} usuários do plano`;
  }
  get lotado(): boolean { return this.limite !== null && this.ocupados >= this.limite; }

  get filtrados(): AdminUser[] {
    const q = this.busca.trim().toLowerCase();
    return q ? this.members.filter((m) => `${m.name} ${m.email} ${this.nomePerfil(m.role)}`.toLowerCase().includes(q)) : this.members;
  }

  ngOnInit(): void { this.load(); }

  load(): void {
    this.loading = true;
    this.erro = null;
    forkJoin({ users: this.usuarios.getUsers(), perfis: this.perfisHttp.opcoes() }).subscribe({
      next: ({ users, perfis }) => {
        this.perfis = perfis;
        this.members = [...users].sort((a, b) => a.name.localeCompare(b.name, 'pt-BR'));
        this.loading = false;
      },
      error: (e: Error) => { this.erro = e?.message || 'Não foi possível carregar a equipe.'; this.loading = false; }
    });
  }

  nomePerfil(role: string): string {
    const r = (role || '').toUpperCase();
    return this.perfis.find((p) => p.valor.toUpperCase() === r)?.nome
      ?? (r.startsWith('PERFIL:') ? 'Perfil removido' : r.charAt(0) + r.slice(1).toLowerCase());
  }

  valorPerfil(role: string): string {
    const r = (role || '').toUpperCase();
    return this.perfis.find((p) => p.valor.toUpperCase() === r)?.valor ?? role;
  }

  statusView(status: string): { label: string; color: string; bg: string } {
    return STATUS[status] ?? { label: status, color: '#616161', bg: '#f5f5f5' };
  }

  convidar(): void {
    if (this.lotado) {
      this.snackBar.open('Limite de usuários do plano atingido. Faça upgrade em Administração > Assinatura.', 'Fechar', { duration: 5000 });
      return;
    }
    const data: ConvidarData = { perfis: this.perfis, franquia: this.franquia, ilimitado: this.limite === null };
    this.dialog.open(ConvidarDialogComponent, { width: '480px', panelClass: 'assinatura-dialog-panel', data }).afterClosed()
      .subscribe((u: AdminUser | undefined) => {
        if (u) {
          this.snackBar.open(`Convite enviado para ${u.email}`, 'Fechar', { duration: 3500 });
          this.load();
        }
      });
  }

  alterarPerfil(m: AdminUser, role: string): void {
    if (!role || role.toUpperCase() === (m.role || '').toUpperCase()) { return; }
    this.salvando.add(m.id);
    this.usuarios.updateUser({ ...m, role: role as AdminUser['role'] }).subscribe({
      next: (u) => {
        this.salvando.delete(m.id);
        this.members = this.members.map((x) => (x.id === u.id ? u : x));
        this.snackBar.open(`Perfil de ${m.name} alterado para ${this.nomePerfil(role)}`, 'Fechar', { duration: 3000 });
      },
      error: (e: Error) => {
        this.salvando.delete(m.id);
        this.members = [...this.members];
        this.snackBar.open(e?.message || 'Não foi possível alterar o perfil.', 'Fechar', { duration: 5000 });
      }
    });
  }

  reenviar(m: AdminUser): void {
    this.usuarios.resetPassword(m.id).subscribe({
      next: () => this.snackBar.open(`Convite reenviado para ${m.email}`, 'Fechar', { duration: 3000 }),
      error: (e: Error) => this.snackBar.open(e?.message || 'Não foi possível reenviar o convite.', 'Fechar', { duration: 5000 })
    });
  }

  remover(member: AdminUser): void {
    const data: ConfirmDialogData = {
      title: 'Remover usuário',
      message: `Deseja remover ${member.name} da equipe? O acesso é encerrado imediatamente. Esta ação pode ser desfeita reenviando o convite.`,
      icon: 'person_remove', iconColor: '#f44336', confirmText: 'Remover', confirmColor: 'warn'
    };
    this.dialog.open(ConfirmarAcaoDialogComponent, { width: '420px', data }).afterClosed().subscribe((ok) => {
      if (!ok) { return; }
      this.usuarios.remover(member.id).subscribe({
        next: () => {
          this.members = this.members.filter((m) => m.id !== member.id);
          this.snackBar.open(`${member.name} removido(a) da equipe`, 'Fechar', { duration: 3000 });
        },
        error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
      });
    });
  }
}
