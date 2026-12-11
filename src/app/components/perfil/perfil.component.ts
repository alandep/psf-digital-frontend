import { Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Subscription, catchError } from 'rxjs';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatDividerModule } from '@angular/material/divider';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { ContaPerfil, UserAvatarService } from '../../../services/userAvatarService';
import { InputMaskDirective } from '../../shared/directives/input-mask.directive';
import { aplicarErrosCampos, tratarErro } from '../../services/http-erro';
import { environment } from '../../../environments/environment';
import { AlterarSenhaDialogComponent } from './alterar-senha-dialog.component';

const ROTULOS: Record<string, string> = { nome: 'Nome', telefone: 'Telefone', cargo: 'Cargo', departamento: 'Departamento', tema: 'Tema' };

/** Meu Perfil sobre /bff/conta (dados, tema, foto no Cloud Storage e senha). Sem mock. */
@Component({
  selector: 'app-perfil',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, MatCardModule, MatFormFieldModule, MatInputModule, MatButtonModule, MatIconModule,
    MatSelectModule, MatSlideToggleModule, MatSnackBarModule, MatDividerModule, MatTooltipModule, MatProgressBarModule, MatDialogModule,
    InputMaskDirective],
  templateUrl: './perfil.component.html',
  styleUrls: ['./perfil.component.scss']
})
export class PerfilComponent implements OnInit, OnDestroy {
  private fb = inject(FormBuilder);
  private snackBar = inject(MatSnackBar);
  private http = inject(HttpClient);
  private dialog = inject(MatDialog);
  private avatarService = inject(UserAvatarService);
  private avatarSub?: Subscription;
  private readonly api = `${environment.bffBaseUrl}/bff/conta`;

  carregando = false;
  salvando = false;
  enviandoFoto = false;
  erro: string | null = null;
  erros: string[] = [];
  darkMode = false;
  avatarUrl: string | null = null;
  perfil: ContaPerfil | null = null;
  readonly fusoNavegador = Intl.DateTimeFormat().resolvedOptions().timeZone;

  profileForm: FormGroup = this.fb.group({
    nome: ['', [Validators.required, Validators.minLength(3), Validators.maxLength(160)]],
    email: [{ value: '', disabled: true }],
    cargo: ['', Validators.maxLength(120)],
    empresa: [{ value: '', disabled: true }],
    telefone: [''],
    departamento: ['', Validators.maxLength(120)]
  });

  ngOnInit(): void {
    this.avatarSub = this.avatarService.avatar$.subscribe((url) => (this.avatarUrl = url));
    this.carregar();
  }

  ngOnDestroy(): void { this.avatarSub?.unsubscribe(); }

  carregar(): void {
    this.carregando = true;
    this.erro = null;
    this.http.get<ContaPerfil>(`${this.api}/perfil`).pipe(catchError(tratarErro('Meu Perfil'))).subscribe({
      next: (p) => { this.aplicar(p); this.carregando = false; },
      error: (e: Error) => { this.erro = e.message; this.carregando = false; }
    });
  }

  private aplicar(p: ContaPerfil): void {
    this.perfil = p;
    this.darkMode = p.tema === 'DARK';
    this.profileForm.patchValue({ nome: p.nome, email: p.email, cargo: p.cargo ?? '', empresa: p.empresa ?? '', telefone: p.telefone ?? '',
      departamento: p.departamento ?? '' });
    this.profileForm.markAsPristine();
    this.avatarService.aplicar(p);
  }

  onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) { return; }
    if (!['image/png', 'image/jpeg', 'image/webp'].includes(file.type)) {
      this.snackBar.open('Envie uma imagem PNG, JPEG ou WEBP.', 'Fechar', { duration: 4000 });
      return;
    }
    if (file.size > 2 * 1024 * 1024) {
      this.snackBar.open('A imagem deve ter até 2 MB.', 'Fechar', { duration: 4000 });
      return;
    }
    this.enviandoFoto = true;
    this.avatarService.enviarFoto(file).pipe(catchError(tratarErro('Meu Perfil'))).subscribe({
      next: (p) => { this.enviandoFoto = false; this.perfil = p; this.snackBar.open('Foto atualizada', 'Fechar', { duration: 3000 }); },
      error: (e: Error) => { this.enviandoFoto = false; this.snackBar.open(e.message, 'Fechar', { duration: 5000 }); }
    });
  }

  removeAvatar(): void {
    this.avatarService.removerFoto().pipe(catchError(tratarErro('Meu Perfil'))).subscribe({
      next: (p) => { this.perfil = p; this.snackBar.open('Foto removida', 'Fechar', { duration: 3000 }); },
      error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
    });
  }

  toggleDarkMode(): void {
    this.darkMode = !this.darkMode;
    UserAvatarService.aplicarTema(this.darkMode);
    this.profileForm.markAsDirty();
  }

  changePassword(): void {
    this.dialog.open(AlterarSenhaDialogComponent, { width: '460px', autoFocus: false }).afterClosed().subscribe((ok) => {
      if (ok) { this.snackBar.open('Senha alterada com sucesso', 'Fechar', { duration: 3500 }); }
    });
  }

  msg(campo: string, padrao: string): string {
    return (this.profileForm.get(campo)?.getError('servidor') as string) ?? padrao;
  }

  saveProfile(): void {
    if (this.profileForm.invalid) { this.profileForm.markAllAsTouched(); return; }
    this.salvando = true;
    this.erros = [];
    const v = this.profileForm.getRawValue();
    this.http.put<ContaPerfil>(`${this.api}/perfil`, { nome: v.nome, telefone: v.telefone || null, cargo: v.cargo || null,
      departamento: v.departamento || null, tema: this.darkMode ? 'DARK' : 'LIGHT' }).pipe(catchError(tratarErro('Meu Perfil'))).subscribe({
      next: (p) => { this.salvando = false; this.aplicar(p); this.snackBar.open('Perfil atualizado', 'Fechar', { duration: 3000 }); },
      error: (e: Error) => { this.salvando = false; const l = aplicarErrosCampos(this.profileForm, e, ROTULOS); this.erros = l.length ? l : [e.message]; }
    });
  }
}
