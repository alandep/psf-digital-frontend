import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';

import { DueDiligenceHttpService, mensagemErroCompliance } from '../../../services/compliance/due-diligence-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import {
  RISCO_LABEL, Resolucao, STATUS_SCREENING_LABEL, ScreeningDetalhe, TIPO_SCREENING_LABEL,
} from '../../../../types/due-diligence';

/** Detalhe + Resolução de Screening (Requisito 9): resumo, verificações, matches, histórico, evidências e decisão. */
@Component({
  selector: 'app-resolucao-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatButtonToggleModule, MatFormFieldModule,
    MatIconModule, MatInputModule, MatProgressBarModule, RefAutocompleteComponent],
  template: `
    <h2 mat-dialog-title><mat-icon>gavel</mat-icon> {{ podeResolver() ? 'Resolução de Screening' : 'Screening' }}</h2>
    @if (carregando()) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
    <mat-dialog-content>
      @if (erro(); as e) { <div class="form-error" role="alert"><mat-icon>error_outline</mat-icon>{{ e }}</div> }
      @if (detalhe(); as d) {
        @let s = d.screening;
        <div class="resumo">
          <div><b>{{ s.entityName }}</b> · {{ s.entityCountryName ?? s.entityCountry }} · {{ s.document }}</div>
          <div class="pills">
            <span class="pill">{{ s.tipoScreening ? tipoLabel[s.tipoScreening] : '—' }}</span>
            <span class="pill">{{ statusLabel[s.status] }}</span>
            <span class="pill">Risco {{ s.riskLevel ? riscoLabel[s.riskLevel] : '—' }}</span>
            <span class="pill">SLA {{ s.prazoSla ? (s.prazoSla | date: 'dd/MM/yyyy') : '—' }}</span>
          </div>
        </div>
        <h4>Verificações</h4>
        @for (v of d.verificacoes; track v.tipo) {
          <div class="linha"><b>{{ tipoLabel[v.tipo] }}</b><span class="st">{{ v.status }}</span><span class="muted">{{ v.motivo }}</span></div>
        } @empty { <p class="muted">Nenhuma verificação registrada.</p> }
        @if (d.sancoes.length) {
          <h4>Correspondências em listas de sanções</h4>
          @for (m of d.sancoes; track m.id) {
            <div class="linha"><span>{{ m.entradaNome ?? 'Sem correspondência' }}</span><span class="muted">{{ m.listaNome }}</span>
              <span class="st">{{ m.confiancaPercentual }}% · {{ m.status }}</span></div>
          }
        }
        <h4>Evidências</h4>
        @for (a of d.arquivos; track a.id) {
          <div class="linha"><mat-icon>attach_file</mat-icon><span>{{ a.nome }}</span>
            <button mat-icon-button (click)="baixar(a.id)" aria-label="Baixar"><mat-icon>download</mat-icon></button></div>
        } @empty { <p class="muted">Nenhuma evidência.</p> }
        @if (podeResolver()) {
          <input #arq type="file" hidden accept="application/pdf,image/png,image/jpeg" (change)="anexar(arq)">
          <button mat-stroked-button type="button" (click)="arq.click()"><mat-icon>upload_file</mat-icon> Anexar evidência</button>
          <form [formGroup]="form" class="decisao">
            <span class="lbl">Resolução *</span>
            <mat-button-toggle-group formControlName="resolution">
              <mat-button-toggle value="APROVAR"><mat-icon>check_circle</mat-icon> Aprovar</mat-button-toggle>
              <mat-button-toggle value="REJEITAR"><mat-icon>cancel</mat-icon> Rejeitar</mat-button-toggle>
              <mat-button-toggle value="ESCALAR"><mat-icon>trending_up</mat-icon> Escalar</mat-button-toggle>
            </mat-button-toggle-group>
            @if (form.controls.resolution.value === 'ESCALAR') {
              <app-ref-autocomplete label="Encaminhar para analista" formControlName="analystId" [options]="analistas()"></app-ref-autocomplete>
            }
            <mat-form-field appearance="outline" class="full">
              <mat-label>Justificativa</mat-label>
              <textarea matInput formControlName="justification" rows="4" required></textarea>
              <mat-hint align="end">{{ form.controls.justification.value.trim().length }}/20 mínimo</mat-hint>
              <mat-error>{{ form.controls.justification.getError('servidor') ?? 'Informe ao menos 20 caracteres' }}</mat-error>
            </mat-form-field>
          </form>
        }
        <h4>Histórico</h4>
        @for (h of d.historico; track h.id) {
          <div class="linha"><span class="muted">{{ h.ocorridoEm | date: 'dd/MM/yyyy HH:mm' }}</span><b>{{ h.evento }}</b><span class="muted">{{ h.usuarioNome }}</span></div>
        }
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" (click)="ref.close(alterou)">Fechar</button>
      @if (podeResolver()) {
        <button mat-stroked-button type="button" [disabled]="carregando()" (click)="reverificar()"><mat-icon>refresh</mat-icon> Reverificar</button>
        <button mat-flat-button color="primary" type="button" [disabled]="carregando()" (click)="confirmar()"><mat-icon>done</mat-icon> Confirmar</button>
      }
    </mat-dialog-actions>
  `,
  styles: [`
    h2 { display: flex; align-items: center; gap: 8px; } h4 { margin: 16px 0 6px; }
    .resumo { background: #f5f7fa; border-radius: 8px; padding: 10px 12px; }
    .pills { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 6px; }
    .pill { background: #e3f2fd; color: #0d47a1; border-radius: 12px; padding: 2px 10px; font-size: 12px; }
    .linha { display: flex; align-items: center; gap: 10px; padding: 4px 0; border-bottom: 1px solid #eee; font-size: 13px; }
    .st { font-weight: 600; } .muted { color: #757575; font-size: 12px; }
    .decisao { display: flex; flex-direction: column; gap: 8px; margin-top: 12px; .lbl { font-size: 12px; color: #616161; } }
    .full { width: 100%; }
    .form-error { display: flex; gap: 8px; align-items: center; background: #ffebee; color: #b71c1c; padding: 10px; border-radius: 8px; }
  `],
})
export class ResolucaoDialogComponent implements OnInit {
  readonly ref = inject<MatDialogRef<ResolucaoDialogComponent, boolean>>(MatDialogRef);
  private readonly data = inject<{ id: string }>(MAT_DIALOG_DATA);
  private readonly svc = inject(DueDiligenceHttpService);
  private readonly destroyRef = inject(DestroyRef);

  readonly tipoLabel = TIPO_SCREENING_LABEL;
  readonly statusLabel = STATUS_SCREENING_LABEL;
  readonly riscoLabel = RISCO_LABEL;
  readonly detalhe = signal<ScreeningDetalhe | null>(null);
  readonly analistas = signal<RefOption[]>([]);
  readonly carregando = signal(true);
  readonly erro = signal<string | null>(null);
  alterou = false;

  readonly form = new FormGroup({
    resolution: new FormControl<Resolucao | ''>('', { nonNullable: true, validators: [Validators.required] }),
    justification: new FormControl('', { nonNullable: true, validators: [Validators.required, (c) => String(c.value ?? '').trim().length >= 20 ? null : { min: true }] }),
    analystId: new FormControl('', { nonNullable: true }),
  });

  podeResolver(): boolean {
    const d = this.detalhe();
    return !!d && d.screening.status !== 'CONCLUIDO';
  }

  ngOnInit(): void {
    this.carregar();
    this.svc.analistas().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (l) => this.analistas.set(l.map((a) => ({ value: a.id, nome: a.nome }))), error: () => undefined,
    });
  }

  private carregar(): void {
    this.carregando.set(true);
    this.svc.obter(this.data.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => { this.detalhe.set(d); this.carregando.set(false); },
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroCompliance(e, 'Due Diligence')); },
    });
  }

  private aplicar(d: ScreeningDetalhe): void {
    this.detalhe.set(d);
    this.alterou = true;
    this.carregando.set(false);
    this.erro.set(null);
  }

  confirmar(): void {
    const d = this.detalhe();
    this.form.markAllAsTouched();
    if (!d || this.form.invalid) return;
    const v = this.form.getRawValue();
    this.carregando.set(true);
    this.svc.resolver(d.screening.id, {
      resolution: v.resolution as Resolucao, justification: v.justification.trim(), version: d.screening.version,
      analystId: v.resolution === 'ESCALAR' ? v.analystId || null : null,
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (n) => { this.aplicar(n); this.ref.close(true); },
      error: (e: Error & { errors?: { field?: string; message?: string }[] }) => {
        this.carregando.set(false);
        for (const it of e.errors ?? []) {
          const c = it.field ? this.form.get(it.field) : null;
          if (c) c.setErrors({ servidor: it.message });
        }
        this.erro.set(mensagemErroCompliance(e, 'Due Diligence'));
      },
    });
  }

  reverificar(): void {
    this.carregando.set(true);
    this.svc.reverificar(this.data.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => this.aplicar(d),
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroCompliance(e, 'Due Diligence')); },
    });
  }

  anexar(input: HTMLInputElement): void {
    const f = input.files?.[0];
    input.value = '';
    if (!f) return;
    this.carregando.set(true);
    this.svc.anexarEvidencia(this.data.id, f).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.alterou = true; this.carregar(); },
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroCompliance(e, 'Due Diligence')); },
    });
  }

  baixar(arquivoId: string): void {
    this.svc.download(this.data.id, arquivoId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => window.open(d.url, '_blank', 'noopener'),
      error: (e) => this.erro.set(mensagemErroCompliance(e, 'Due Diligence')),
    });
  }
}
