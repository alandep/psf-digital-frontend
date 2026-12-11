import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';

import { RegulamentacoesHttpService, mensagemErroRegulamentacao } from '../../../../services/compliance/regulamentacoes-http.service';
import { HasPermissionDirective } from '../../../../directives/has-permission.directive';
import {
  CATEGORIA_LABEL, CRITICIDADE_LABEL, IaResumo, OcrResultado, RegulamentacaoDetalhe, STATUS_LABEL, TIPO_LABEL,
} from '../../../../../types/regulamentacoes';
import { REGULAMENTACAO_CAMPOS, RegulamentacaoDialogComponent } from '../regulamentacao-dialog/regulamentacao-dialog.component';

export interface RegulamentacaoDetailData { id: string; }

/**
 * Detalhe da regulamentação (Requisito 3.5): dados, impacto do Motor_Impacto com links, histórico de alterações,
 * anexos no Cloud Storage com OCR e resumo de IA (Vertex AI) sobre os números já calculados. Fecha com `true`
 * quando algo foi alterado.
 */
@Component({
  selector: 'app-regulamentacao-detail-dialog',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, RouterLink, MatDialogModule, MatButtonModule, MatIconModule, MatProgressBarModule, MatTabsModule,
    MatTooltipModule, HasPermissionDirective],
  templateUrl: './regulamentacao-detail-dialog.component.html',
  styleUrls: ['./regulamentacao-detail-dialog.component.scss'],
})
export class RegulamentacaoDetailDialogComponent implements OnInit {
  private readonly data = inject<RegulamentacaoDetailData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<RegulamentacaoDetailDialogComponent, boolean>>(MatDialogRef);
  private readonly svc = inject(RegulamentacoesHttpService);
  private readonly dialog = inject(MatDialog);
  private readonly destroyRef = inject(DestroyRef);

  readonly detalhe = signal<RegulamentacaoDetalhe | null>(null);
  readonly carregando = signal(true);
  readonly erro = signal<string | null>(null);
  readonly ia = signal<IaResumo | null>(null);
  readonly iaCarregando = signal(false);
  readonly iaErro = signal<string | null>(null);
  readonly enviando = signal(false);
  readonly ocr = signal<OcrResultado | null>(null);
  readonly rotulos = REGULAMENTACAO_CAMPOS;
  private alterou = false;

  ngOnInit(): void {
    this.carregar();
  }

  carregar(): void {
    this.carregando.set(true);
    this.svc.obter(this.data.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => { this.detalhe.set(d); this.carregando.set(false); this.erro.set(null); },
      error: (e) => { this.carregando.set(false); this.erro.set(mensagemErroRegulamentacao(e)); },
    });
  }

  editar(): void {
    const d = this.detalhe();
    if (!d) return;
    this.dialog.open(RegulamentacaoDialogComponent, {
      width: '920px', maxWidth: '96vw', maxHeight: '94vh', autoFocus: false, data: { regulamentacao: d.regulamentacao },
    }).afterClosed().subscribe((novo) => { if (novo) { this.detalhe.set(novo); this.alterou = true; this.ia.set(null); } });
  }

  gerarIa(): void {
    this.iaCarregando.set(true);
    this.iaErro.set(null);
    this.svc.ia(this.data.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => { this.ia.set(r); this.iaCarregando.set(false); },
      error: (e) => { this.iaCarregando.set(false); this.iaErro.set(mensagemErroRegulamentacao(e)); },
    });
  }

  anexar(input: HTMLInputElement): void {
    const f = input.files?.[0];
    input.value = '';
    if (!f) return;
    this.enviando.set(true);
    this.svc.anexar(this.data.id, f).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => { this.enviando.set(false); this.alterou = true; this.carregar(); },
      error: (e) => { this.enviando.set(false); this.erro.set(mensagemErroRegulamentacao(e)); },
    });
  }

  baixar(arquivoId: string): void {
    this.svc.download(this.data.id, arquivoId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (d) => window.open(d.url, '_blank', 'noopener'),
      error: (e) => this.erro.set(mensagemErroRegulamentacao(e)),
    });
  }

  lerComIa(arquivoId: string): void {
    this.enviando.set(true);
    this.svc.ocrAnexo(this.data.id, arquivoId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (r) => { this.enviando.set(false); this.ocr.set(r); this.carregar(); },
      error: (e) => { this.enviando.set(false); this.erro.set(mensagemErroRegulamentacao(e)); },
    });
  }

  fechar(): void {
    this.ref.close(this.alterou);
  }

  categoria(v: string): string { return CATEGORIA_LABEL[v as keyof typeof CATEGORIA_LABEL] ?? v; }
  tipo(v: string): string { return TIPO_LABEL[v as keyof typeof TIPO_LABEL] ?? v; }
  status(v: string): string { return STATUS_LABEL[v as keyof typeof STATUS_LABEL] ?? v; }
  criticidade(v: string): string { return CRITICIDADE_LABEL[v as keyof typeof CRITICIDADE_LABEL] ?? v; }
  campo(v?: string | null): string { return v ? this.rotulos[v] ?? v : ''; }
  dataBr(iso?: string | null): string { return iso ? iso.split('-').reverse().join('/') : '—'; }
  tamanho(b: number): string { return b > 1048576 ? `${(b / 1048576).toFixed(1)} MB` : `${Math.ceil(b / 1024)} KB`; }
}
