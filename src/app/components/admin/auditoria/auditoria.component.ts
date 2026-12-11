import { AfterViewInit, ChangeDetectionStrategy, Component, DestroyRef, OnInit, ViewChild, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { debounceTime, finalize } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule } from '@angular/material/menu';
import { MatPaginator, MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatTableDataSource, MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';

import {
  ACAO_AUDIT_LABEL, AuditoriaHttpService, AuditoriaKpis, EventoAuditoria, FiltroAuditoria, MODULO_AUDIT_LABEL,
} from '../../../services/admin/auditoria-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { baixarBlob } from '../../../services/compliance/due-diligence-http.service';
import { tempoRelativo } from '../../../services/notificacoes/notificacoes-http.service';
import { HasPermissionDirective } from '../../../directives/has-permission.directive';
import { toIsoDate } from '../../../shared/date/date-utils';
import { PT_BR_DATE_PROVIDERS } from '../../../shared/date/pt-br-date-adapter';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';

const CLASSE_ACAO: Record<string, string> = {
  CRIACAO: 'action-create', ATUALIZACAO: 'action-update', EXCLUSAO: 'action-delete', EXPORTACAO: 'action-export',
  IMPORTACAO: 'action-import', APROVACAO: 'action-approve', REJEICAO: 'action-reject', ASSINATURA: 'action-sign',
  LOGIN: 'action-login', IA: 'action-ia', EXECUCAO: 'action-execute', SEGURANCA: 'action-security',
};

/** Trilha de Auditoria integrada a /bff/admin/auditoria (eventos registrados automaticamente pelo BFF). Sem mock. */
@Component({
  selector: 'app-auditoria',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  providers: [...PT_BR_DATE_PROVIDERS],
  imports: [DatePipe, ReactiveFormsModule, MatButtonModule, MatCardModule, MatDatepickerModule, MatFormFieldModule, MatIconModule,
    MatInputModule, MatMenuModule, MatPaginatorModule, MatProgressBarModule, MatSelectModule, MatSlideToggleModule, MatSnackBarModule,
    MatTableModule, MatTooltipModule, HasPermissionDirective, RefAutocompleteComponent],
  templateUrl: './auditoria.component.html',
  styleUrls: ['./auditoria.component.scss', './auditoria.integracao.scss'],
})
export class AuditoriaComponent implements OnInit, AfterViewInit {
  private readonly api = inject(AuditoriaHttpService);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);

  @ViewChild(MatPaginator) paginator!: MatPaginator;

  readonly dataSource = new MatTableDataSource<EventoAuditoria>([]);
  readonly kpis = signal<AuditoriaKpis | null>(null);
  readonly usuarios = signal<RefOption[]>([]);
  readonly carregando = signal(false);
  readonly exportando = signal(false);
  readonly erro = signal<string | null>(null);
  readonly total = signal(0);
  readonly aberto = signal<string | null>(null);
  readonly acaoLabel: Record<string, string | undefined> = ACAO_AUDIT_LABEL;
  readonly moduloLabel: Record<string, string | undefined> = MODULO_AUDIT_LABEL;
  readonly acoes = Object.keys(ACAO_AUDIT_LABEL);
  readonly modulos = Object.keys(MODULO_AUDIT_LABEL);
  readonly colunas = ['quando', 'usuario', 'acao', 'modulo', 'entidade', 'descricao', 'ip', 'expandir'];
  readonly tempo = (iso: string) => { const t = tempoRelativo(iso); return t === 'agora' ? 'agora' : /\d+ (min|h|d)$/.test(t) ? `${t} atrás` : t; };
  readonly filtros = new FormGroup({
    q: new FormControl('', { nonNullable: true }),
    acao: new FormControl('', { nonNullable: true }),
    modulo: new FormControl('', { nonNullable: true }),
    usuarioId: new FormControl('', { nonNullable: true }),
    dataInicio: new FormControl<Date | null>(null),
    dataFim: new FormControl<Date | null>(null),
    critico: new FormControl(false, { nonNullable: true }),
  });

  ngOnInit(): void {
    this.api.usuarios().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => this.usuarios.set(l.map((u) => ({ value: u.id, nome: u.nome, codigo: u.email }))), error: () => undefined,
    });
    this.filtros.valueChanges.pipe(debounceTime(350), takeUntilDestroyed(this.destroyRef)).subscribe(() => this.carregar());
    this.carregar();
  }

  ngAfterViewInit(): void { this.dataSource.paginator = this.paginator; }

  private filtro(): FiltroAuditoria {
    const v = this.filtros.getRawValue();
    return { q: v.q, acao: v.acao, modulo: v.modulo, usuarioId: v.usuarioId, dataInicio: toIsoDate(v.dataInicio),
      dataFim: toIsoDate(v.dataFim), critico: v.critico ? 'true' : '' };
  }

  carregar(): void {
    const f = this.filtro();
    this.carregando.set(true);
    this.erro.set(null);
    this.api.kpis(f).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (k) => this.kpis.set(k), error: () => this.kpis.set(null) });
    this.api.listar(f).pipe(finalize(() => this.carregando.set(false)), takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => { this.dataSource.data = l; this.total.set(l.length); },
      error: (e: Error) => { this.dataSource.data = []; this.total.set(0); this.erro.set(e.message); },
    });
  }

  alternar(id: string): void { this.aberto.set(this.aberto() === id ? null : id); }

  limpar(): void { this.filtros.reset({ q: '', acao: '', modulo: '', usuarioId: '', dataInicio: null, dataFim: null, critico: false }); }

  exportar(tipo: 'csv' | 'xlsx' | 'pdf'): void {
    this.exportando.set(true);
    this.api.arquivo(tipo, this.filtro()).pipe(finalize(() => this.exportando.set(false))).subscribe({
      next: (b) => baixarBlob(b, `trilha-auditoria.${tipo}`),
      error: (e: Error) => this.snack.open(e.message, 'Fechar', { duration: 5000 }),
    });
  }

  classeAcao(a: string): string { return CLASSE_ACAO[a] ?? ''; }

  navegador(ua: string | null): string {
    if (!ua) return '—';
    const b = /Edg\/(\d+)/.exec(ua) ? `Edge ${/Edg\/(\d+)/.exec(ua)![1]}` : /Chrome\/(\d+)/.exec(ua) ? `Chrome ${/Chrome\/(\d+)/.exec(ua)![1]}`
      : /Firefox\/(\d+)/.exec(ua) ? `Firefox ${/Firefox\/(\d+)/.exec(ua)![1]}` : /Safari\//.test(ua) ? 'Safari' : 'Outro';
    const os = /Windows NT 10/.test(ua) ? 'Windows 10/11' : /Mac OS X/.test(ua) ? 'macOS' : /Android/.test(ua) ? 'Android'
      : /iPhone|iPad/.test(ua) ? 'iOS' : /Linux/.test(ua) ? 'Linux' : '';
    return os ? `${b}, ${os}` : b;
  }
}
