import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatTableModule } from '@angular/material/table';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import { aplicarErrosCampos } from '../../../services/http-erro';
import { CATEGORIAS_LINK, InstitucionalHttpService, LinkOficial } from '../../../services/super-admin/institucional-http.service';
import { LinkDialogComponent } from './link-dialog.component';
import { ConfirmarAcaoDialogComponent, ConfirmDialogData } from '../../admin/usuarios/confirmar-acao-dialog/confirmar-acao-dialog.component';
import { AuthProfileService } from '../../../../services/authProfileService';

const ROTULOS: Record<string, string> = {
  companyLegalName: 'Razão social', companyCnpj: 'CNPJ', companyAddress: 'Endereço', mission: 'Missão', vision: 'Visão', values: 'Valores',
  supportEmail: 'E-mail de suporte', commercialEmail: 'E-mail comercial', phone: 'Telefone'
};

/** Conteúdo Institucional sobre /bff/cms/institucional (publicado no site pelo /bff/public). Sem mock. */
@Component({
  selector: 'app-institucional',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, MatCardModule, MatButtonModule, MatIconModule, MatFormFieldModule, MatInputModule,
    MatTableModule, MatSlideToggleModule, MatSnackBarModule, MatProgressBarModule, MatTooltipModule, MatDialogModule, InputMaskDirective],
  templateUrl: './institucional.component.html',
  styleUrls: ['./institucional.component.scss'],
})
export class InstitucionalComponent implements OnInit {
  private http = inject(InstitucionalHttpService);
  private auth = inject(AuthProfileService);
  private fb = inject(FormBuilder);
  private snackBar = inject(MatSnackBar);
  private dialog = inject(MatDialog);

  isLoading = false;
  erro: string | null = null;
  erros: string[] = [];
  avisoIa: string | null = null;
  sugerindo = false;
  form: FormGroup = this.fb.group({
    companyLegalName: ['', Validators.maxLength(200)],
    companyCnpj: [''],
    companyAddress: ['', Validators.maxLength(300)],
    mission: ['', Validators.maxLength(600)],
    vision: ['', Validators.maxLength(600)],
    values: ['', Validators.maxLength(600)],
    supportEmail: ['', Validators.email],
    commercialEmail: ['', Validators.email],
    phone: [''],
  });
  displayedColumns = ['category', 'name', 'url', 'country', 'displayOrder', 'active', 'actions'];
  links: LinkOficial[] = [];
  readonly categorias = CATEGORIAS_LINK;

  get podeEditar(): boolean { return this.auth.can('super-admin/institucional', 'edit'); }

  ngOnInit(): void {
    if (!this.podeEditar) { this.form.disable(); }
    this.load();
  }

  load(): void {
    this.isLoading = true;
    this.erro = null;
    this.http.painel().subscribe({
      next: (p) => {
        this.form.patchValue(p.dados);
        this.form.markAsPristine();
        this.links = p.links;
        this.isLoading = false;
      },
      error: (e: Error) => { this.erro = e.message; this.isLoading = false; }
    });
  }

  trackByLinkId(_: number, row: LinkOficial): string { return row.id; }

  salvar(): void {
    if (this.form.invalid) { this.form.markAllAsTouched(); return; }
    this.isLoading = true;
    this.erros = [];
    this.http.salvarDados(this.form.getRawValue()).subscribe({
      next: (d) => {
        this.form.patchValue(d);
        this.form.markAsPristine();
        this.isLoading = false;
        this.avisoIa = null;
        this.snackBar.open('Conteúdo institucional publicado', 'Fechar', { duration: 3000 });
      },
      error: (e: Error) => { this.isLoading = false; const l = aplicarErrosCampos(this.form, e, ROTULOS); this.erros = l.length ? l : [e.message]; }
    });
  }

  sugerirIa(): void {
    this.sugerindo = true;
    const v = this.form.getRawValue();
    this.http.sugerirTextos({ mission: v.mission, vision: v.vision, values: v.values }).subscribe({
      next: (s) => {
        this.sugerindo = false;
        if (s.origem === 'IA') {
          this.form.patchValue({ mission: s.mission, vision: s.vision ?? v.vision, values: s.values ?? v.values });
          this.form.markAsDirty();
        }
        this.avisoIa = s.aviso;
      },
      error: (e: Error) => { this.sugerindo = false; this.avisoIa = e.message; }
    });
  }

  msg(campo: string, padrao: string): string {
    return (this.form.get(campo)?.getError('servidor') as string) ?? padrao;
  }

  abrirLink(l: LinkOficial | null): void {
    this.dialog.open(LinkDialogComponent, { width: '640px', maxWidth: '95vw', autoFocus: false, data: l }).afterClosed().subscribe((r) => {
      if (r) { this.snackBar.open('Link salvo', 'Fechar', { duration: 3000 }); this.load(); }
    });
  }

  toggleLink(row: LinkOficial): void {
    this.http.alternar(row.id).subscribe({
      next: (u) => {
        this.links = this.links.map((l) => (l.id === u.id ? u : l));
        this.snackBar.open(`Link "${row.nome}" ${u.ativo ? 'ativado' : 'desativado'}`, 'Fechar', { duration: 3000 });
      },
      error: (e: Error) => { this.links = [...this.links]; this.snackBar.open(e.message, 'Fechar', { duration: 5000 }); }
    });
  }

  mover(row: LinkOficial, direcao: 'subir' | 'descer'): void {
    this.http.mover(row.id, direcao).subscribe({
      next: (l) => (this.links = l),
      error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
    });
  }

  excluir(row: LinkOficial): void {
    const data: ConfirmDialogData = { title: 'Excluir link', message: `Excluir o link "${row.nome}" do site?`, icon: 'delete',
      iconColor: '#f44336', confirmText: 'Excluir', confirmColor: 'warn' };
    this.dialog.open(ConfirmarAcaoDialogComponent, { width: '420px', data }).afterClosed().subscribe((ok) => {
      if (!ok) { return; }
      this.http.excluir(row.id).subscribe({
        next: () => { this.links = this.links.filter((l) => l.id !== row.id); this.snackBar.open('Link excluído', 'Fechar', { duration: 3000 }); },
        error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
      });
    });
  }
}
