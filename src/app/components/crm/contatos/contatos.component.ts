import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, OnInit, ViewChild, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { debounceTime, finalize } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatPaginator, MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatSort, MatSortModule } from '@angular/material/sort';
import { MatTableDataSource, MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import { Contato, ContatosHttpService } from '../../../services/crm/contatos-http.service';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { NovoContatoDialogComponent } from '../dialogs/novo-contato-dialog.component';

/** Diretório de contatos dos clientes, integrado a /bff/clientes/contatos. Sem mock. */
@Component({
  selector: 'app-contatos',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule, MatButtonModule, MatCardModule, MatDialogModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatMenuModule, MatPaginatorModule, MatProgressBarModule, MatSelectModule, MatSnackBarModule, MatSortModule,
    MatTableModule, MatTooltipModule, HasPermissionDirective],
  templateUrl: './contatos.component.html',
  styleUrls: ['./contatos.component.scss'],
})
export class ContatosComponent implements OnInit, AfterViewInit {
  private readonly api = inject(ContatosHttpService);
  private readonly fb = inject(FormBuilder);
  private readonly snack = inject(MatSnackBar);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  @ViewChild(MatPaginator) paginator!: MatPaginator;
  @ViewChild(MatSort) sort!: MatSort;

  readonly dataSource = new MatTableDataSource<Contato>([]);
  readonly carregando = signal(false);
  readonly exportando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly total = signal(0);
  readonly colunas = ['nome', 'email', 'telefone', 'cargo', 'clienteNome', 'status', 'acoes'];
  readonly filtros = this.fb.nonNullable.group({ q: '', status: '' });

  ngOnInit(): void {
    this.dataSource.sortingDataAccessor = (c, col) => String((c as unknown as Record<string, unknown>)[col] ?? '').toLowerCase();
    this.filtros.valueChanges.pipe(debounceTime(300), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar());
    this.carregar();
  }

  ngAfterViewInit(): void {
    this.dataSource.paginator = this.paginator;
    this.dataSource.sort = this.sort;
  }

  carregar(): void {
    this.carregando.set(true);
    this.erro.set(null);
    this.api.listar(this.filtros.getRawValue())
      .pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (l) => { this.dataSource.data = l; this.total.set(l.length); },
        error: (e: Error) => { this.dataSource.data = []; this.total.set(0); this.erro.set(e.message); },
      });
  }

  limpar(): void { this.filtros.reset(); }

  novo(): void { this.abrir(undefined); }

  editar(c: Contato): void {
    if (c.origem === 'CLIENTE') {
      this.snack.open('Este é o contato principal do cadastro do cliente. Edite-o em Clientes 360 ou crie um contato completo.', 'OK', { duration: 5000 });
      return;
    }
    this.abrir(c);
  }

  /** Converte o contato principal do cadastro do cliente em contato completo (com cargo, departamento etc.). */
  completar(c: Contato): void {
    const ref = this.dialog.open(NovoContatoDialogComponent, { width: '720px', maxHeight: '90vh', data: { clienteId: c.clienteId } });
    ref.afterOpened().subscribe(() => ref.componentInstance.form.patchValue({
      nome: c.nome, email: c.email ?? '', telefone: c.telefone ?? '', principal: true,
    }));
    ref.afterClosed().subscribe((r) => { if (r) { this.snack.open('Contato salvo.', 'OK', { duration: 3000 }); this.carregar(); } });
  }

  private abrir(c?: Contato): void {
    this.dialog.open(NovoContatoDialogComponent, { width: '720px', maxHeight: '90vh', data: { contato: c } })
      .afterClosed().subscribe((r) => {
        if (r) { this.snack.open(c ? 'Contato atualizado.' : 'Contato criado.', 'OK', { duration: 3000 }); this.carregar(); }
      });
  }

  remover(c: Contato): void {
    if (!confirm(`Excluir o contato "${c.nome}" de ${c.clienteNome}?`)) return;
    this.api.remover(c.id).subscribe({
      next: () => { this.snack.open('Contato excluído.', 'OK', { duration: 3000 }); this.carregar(); },
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  verCliente(c: Contato): void {
    this.router.navigate(['/home-logged/clientes/visao-360'], { queryParams: { q: c.clienteNome } });
  }

  exportar(tipo: 'csv' | 'pdf'): void {
    this.exportando.set(true);
    this.api.relatorio(tipo, this.filtros.getRawValue()).pipe(finalize(() => this.exportando.set(false))).subscribe({
      next: (b) => baixarBlob(b, `contatos.${tipo}`),
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }
}
