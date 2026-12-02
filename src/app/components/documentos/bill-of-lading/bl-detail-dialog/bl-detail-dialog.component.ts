import { ChangeDetectorRef, Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Observable } from 'rxjs';

import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';

import { BILLS_OF_LADING_SERVICE } from '../../../../services/bills-of-lading/bills-of-lading-service.token';
import { apiErrorMessage } from '../../../../services/finance/finance-utils';
import {
  BillOfLading, BLAIInsights, BLDocument, BLOcr, BLOptions, BLStatus, BLTimelineEvent, BLValidation
} from '../../../../../types/bill-of-lading';
import {
  STATUS_FALLBACK_LABEL, TYPE_FALLBACK_LABEL, fmtDate, fmtDateTime, fmtNum, podeEditar, saveBlob, scoreColor,
  severityColor, statusPermitidos
} from '../bl-utils';
import { BlFormDialogComponent, BlFormDialogData } from '../bl-form-dialog/bl-form-dialog.component';

export interface BlDetailDialogData {
  bl: BillOfLading;
  options: BLOptions | null;
}

const MAX_BYTES = 15 * 1024 * 1024;
const MIMES = ['application/pdf', 'image/png', 'image/jpeg'];

@Component({
  selector: 'app-bl-detail-dialog',
  standalone: true,
  imports: [
    CommonModule, MatDialogModule, MatButtonModule, MatIconModule, MatTableModule, MatTabsModule, MatTooltipModule,
    MatCheckboxModule, MatProgressBarModule, MatSnackBarModule
  ],
  template: `
    <div class="bl-detail-dialog">
      <div class="dialog-hero">
        <div class="hero-title">
          <mat-icon class="hero-icon">sailing</mat-icon>
          <div class="hero-text">
            <h2>{{ bl.blNumber }}</h2>
            <div class="hero-badges">
              <span class="status-badge" [ngClass]="bl.status">{{ statusLabel(bl.status) }}</span>
              <span class="type-chip" [ngClass]="bl.type">{{ bl.type }}</span>
            </div>
          </div>
        </div>
        <div class="hero-actions">
          <button mat-raised-button class="hero-raised-btn" (click)="editar()" [disabled]="busy || !editavel"
                  [matTooltip]="editavel ? 'Editar BL' : 'BL não pode mais ser editado'">
            <mat-icon>edit</mat-icon> Editar
          </button>
          <button mat-raised-button class="hero-raised-btn" (click)="validar()" [disabled]="busy">
            <mat-icon>fact_check</mat-icon> Validar
          </button>
          <button mat-raised-button class="hero-raised-btn" *ngFor="let s of proximos" (click)="mudarStatus(s)" [disabled]="busy">
            <mat-icon>arrow_forward</mat-icon> {{ acaoLabel(s) }}
          </button>
          <button mat-raised-button class="hero-raised-btn" (click)="baixarPdf()" [disabled]="busy">
            <mat-icon>picture_as_pdf</mat-icon> PDF
          </button>
          <button mat-icon-button (click)="fechar()" matTooltip="Fechar" class="hero-btn">
            <mat-icon>close</mat-icon>
          </button>
        </div>
      </div>
      <mat-progress-bar *ngIf="busy" mode="indeterminate"></mat-progress-bar>

      <mat-dialog-content class="dialog-body">
        <mat-tab-group>
          <mat-tab label="Informações">
            <div class="tab-content">
              <div class="detail-section">
                <h4>Informações Gerais</h4>
                <div class="detail-grid">
                  <div class="detail-item">
                    <span class="label">Tipo</span>
                    <span class="type-chip" [ngClass]="bl.type">{{ typeLabel(bl) }}</span>
                  </div>
                  <div class="detail-item">
                    <span class="label">Status</span>
                    <span class="status-badge" [ngClass]="bl.status">{{ statusLabel(bl.status) }}</span>
                  </div>
                  <div class="detail-item"><span class="label">Data Emissão</span><span class="value">{{ fmtDate(bl.issueDate) }}</span></div>
                  <div class="detail-item"><span class="label">Embarcado a Bordo</span><span class="value">{{ fmtDate(bl.shippedOnBoard) }}</span></div>
                  <div class="detail-item"><span class="label">Frete</span><span class="value">{{ bl.freightTerms || '-' }}</span></div>
                  <div class="detail-item"><span class="label">Versão</span><span class="value">v{{ bl.version }}</span></div>
                </div>
              </div>

              <div class="detail-section">
                <h4>Partes</h4>
                <div class="detail-grid">
                  <div class="detail-item"><span class="label">Shipper</span><span class="value">{{ bl.shipper || '-' }}</span></div>
                  <div class="detail-item"><span class="label">Consignee</span><span class="value">{{ bl.consignee || '-' }}</span></div>
                  <div class="detail-item"><span class="label">Notify Party</span><span class="value">{{ bl.notifyParty || '-' }}</span></div>
                </div>
              </div>

              <div class="detail-section">
                <h4>Transporte</h4>
                <div class="detail-grid">
                  <div class="detail-item"><span class="label">Vessel</span><span class="value">{{ bl.vessel || '-' }}</span></div>
                  <div class="detail-item"><span class="label">Voyage</span><span class="value">{{ bl.voyage || '-' }}</span></div>
                  <div class="detail-item"><span class="label">Local de Entrega</span><span class="value">{{ bl.placeDelivery || '-' }}</span></div>
                  <div class="detail-item"><span class="label">Porto Embarque</span><span class="value">{{ bl.portLoading || '-' }}</span></div>
                  <div class="detail-item"><span class="label">Porto Descarga</span><span class="value">{{ bl.portDischarge || '-' }}</span></div>
                  <div class="detail-item"><span class="label">Peso Bruto</span><span class="value">{{ fmtNum(bl.grossWeight) }} kg</span></div>
                  <div class="detail-item"><span class="label">Medição</span><span class="value">{{ fmtNum(bl.measurement) }} m³</span></div>
                </div>
              </div>

              <div class="detail-section">
                <h4>Vínculos</h4>
                <div class="detail-grid">
                  <div class="detail-item"><span class="label">Invoice</span><span class="value">{{ bl.linkedInvoiceNumber || '-' }}</span></div>
                  <div class="detail-item"><span class="label">Exportação</span><span class="value">{{ bl.linkedExportNumber || '-' }}</span></div>
                  <div class="detail-item"><span class="label">DU-E</span><span class="value">{{ bl.linkedDueNumber || '-' }}</span></div>
                </div>
              </div>

              <div class="detail-section">
                <h4>Score de Conformidade</h4>
                <div class="score-section">
                  <mat-progress-bar mode="determinate" [value]="bl.complianceScore"
                                    [color]="bl.complianceScore >= 80 ? 'primary' : 'warn'"></mat-progress-bar>
                  <span class="score-value" [ngClass]="scoreClass(bl.complianceScore)">{{ bl.complianceScore }}%</span>
                </div>
              </div>

              <div class="detail-section" *ngIf="bl.description">
                <h4>Descrição da Carga</h4>
                <p class="observations">{{ bl.description }}</p>
              </div>

              <div class="detail-section" *ngIf="bl.observations">
                <h4>Observações</h4>
                <p class="observations">{{ bl.observations }}</p>
              </div>
            </div>
          </mat-tab>

          <mat-tab label="Containers">
            <div class="tab-content">
              <div class="empty-state" *ngIf="bl.containers.length === 0">
                <mat-icon>info</mat-icon><p>Nenhum container informado. Use "Editar" para adicionar.</p>
              </div>
              <div class="containers-list">
                <span *ngFor="let c of bl.containers" class="container-chip">{{ c }}</span>
              </div>
            </div>
          </mat-tab>

          <mat-tab label="Documentos">
            <div class="tab-content">
              <h4 class="section-title">Arquivo do BL</h4>
              <div class="state-msg error" *ngIf="errors.documentos">{{ errors.documentos }}</div>
              <div class="file-box">
                <ng-container *ngIf="arquivo as a; else semArquivo">
                  <mat-icon>description</mat-icon>
                  <div class="file-info">
                    <strong>{{ a.fileName || 'Arquivo' }}</strong>
                    <span>{{ a.mime }}<ng-container *ngIf="a.sizeBytes"> · {{ (a.sizeBytes / 1024) | number:'1.0-0' }} KB</ng-container></span>
                  </div>
                  <button mat-stroked-button (click)="baixarArquivo()" [disabled]="busy"><mat-icon>download</mat-icon> Baixar</button>
                </ng-container>
                <ng-template #semArquivo><span>Nenhum arquivo anexado.</span></ng-template>
                <input #fileInput type="file" hidden accept=".pdf,.png,.jpg,.jpeg,application/pdf,image/png,image/jpeg"
                       (change)="onFile($event)">
                <button mat-raised-button color="primary" (click)="fileInput.click()" [disabled]="busy || !editavel">
                  <mat-icon>upload_file</mat-icon> {{ arquivo ? 'Substituir arquivo' : 'Enviar arquivo' }}
                </button>
              </div>
              <div class="hint">PDF, PNG ou JPEG de até 15 MB. O arquivo é lido por OCR para sugerir os dados.</div>

              <div class="ocr-box" *ngIf="ocr">
                <h4 class="section-title">Resultado do OCR</h4>
                <p>Confiança: <strong>{{ ocr.score }}%</strong><span *ngIf="ocr.needsReview"> · requer revisão</span></p>
                <ul *ngIf="ocr.discrepancies?.length"><li *ngFor="let d of ocr.discrepancies">{{ d }}</li></ul>
                <table class="sug-table" *ngIf="ocr.sugestoes?.length; else semSugestoes">
                  <thead><tr><th></th><th>Campo</th><th>Valor atual</th><th>Valor sugerido</th><th>Confiança</th></tr></thead>
                  <tbody>
                    <tr *ngFor="let s of ocr.sugestoes">
                      <td><mat-checkbox [checked]="selecionadas.has(s.campo)" (change)="toggleSugestao(s.campo, $event.checked)"></mat-checkbox></td>
                      <td>{{ s.campo }}</td>
                      <td>{{ s.valorAtual || '-' }}</td>
                      <td>{{ s.valorSugerido || '-' }}</td>
                      <td>{{ s.confianca }}%</td>
                    </tr>
                  </tbody>
                </table>
                <ng-template #semSugestoes><p>Nenhuma sugestão de alteração.</p></ng-template>
                <button mat-raised-button color="primary" *ngIf="ocr.sugestoes?.length" (click)="aplicarSugestoes()"
                        [disabled]="busy || selecionadas.size === 0">
                  <mat-icon>done_all</mat-icon> Aplicar selecionadas
                </button>
              </div>

              <h4 class="section-title">Documentos relacionados</h4>
              <table mat-table [dataSource]="relacionados" class="related-table" *ngIf="relacionados.length > 0">
                <ng-container matColumnDef="documentType">
                  <th mat-header-cell *matHeaderCellDef>Tipo</th>
                  <td mat-cell *matCellDef="let d">{{ d.documentType }}</td>
                </ng-container>
                <ng-container matColumnDef="documentNumber">
                  <th mat-header-cell *matHeaderCellDef>Número</th>
                  <td mat-cell *matCellDef="let d">{{ d.documentNumber }}</td>
                </ng-container>
                <ng-container matColumnDef="status">
                  <th mat-header-cell *matHeaderCellDef>Situação</th>
                  <td mat-cell *matCellDef="let d">{{ d.status || '-' }}</td>
                </ng-container>
                <tr mat-header-row *matHeaderRowDef="relatedColumns"></tr>
                <tr mat-row *matRowDef="let row; columns: relatedColumns;"></tr>
              </table>
              <p *ngIf="relacionados.length === 0 && !loading.documentos">Nenhum documento relacionado.</p>
            </div>
          </mat-tab>

          <mat-tab label="Validação">
            <div class="tab-content">
              <div class="state-msg" *ngIf="loading.validacoes">Carregando...</div>
              <div class="state-msg error" *ngIf="errors.validacoes">{{ errors.validacoes }}</div>
              <div class="empty-state" *ngIf="!loading.validacoes && !errors.validacoes && validacoes.length === 0">
                <mat-icon>info</mat-icon><p>Nenhuma validação registrada. Use "Validar" para calcular.</p>
              </div>
              <ng-container *ngIf="validacoesBasicas.length > 0">
                <h4 class="section-title">Verificações do BL</h4>
                <ng-container *ngFor="let v of validacoesBasicas"><ng-container *ngTemplateOutlet="validacaoTpl; context: { $implicit: v }"></ng-container></ng-container>
              </ng-container>
              <ng-container *ngIf="validacoesCruzadas.length > 0">
                <h4 class="section-title">Conferência cruzada (invoice, packing list, DU-E)</h4>
                <ng-container *ngFor="let v of validacoesCruzadas"><ng-container *ngTemplateOutlet="validacaoTpl; context: { $implicit: v }"></ng-container></ng-container>
              </ng-container>
              <ng-template #validacaoTpl let-v>
                <div class="validation-item" [ngClass]="'validation-' + validationColor(v.status)">
                  <mat-icon>{{ validationIcon(v.status) }}</mat-icon>
                  <div class="validation-info">
                    <div class="validation-header">
                      <strong>{{ v.checkName }}</strong>
                      <span class="severity-badge" [ngClass]="'severity-' + severityColor(v.severity)">{{ v.severity }}</span>
                    </div>
                    <span>{{ v.message }}</span>
                    <span class="validation-suggestion" *ngIf="v.suggestion"><mat-icon>lightbulb</mat-icon> {{ v.suggestion }}</span>
                  </div>
                </div>
              </ng-template>
            </div>
          </mat-tab>

          <mat-tab label="Timeline">
            <div class="tab-content">
              <div class="state-msg" *ngIf="loading.timeline">Carregando...</div>
              <div class="state-msg error" *ngIf="errors.timeline">{{ errors.timeline }}</div>
              <div class="empty-state" *ngIf="!loading.timeline && !errors.timeline && timeline.length === 0">
                <mat-icon>info</mat-icon><p>Nenhum evento registrado.</p>
              </div>
              <div class="timeline-event" *ngFor="let e of timeline">
                <div class="timeline-event-header">
                  <h4>{{ e.event }}</h4>
                  <span class="timeline-date">{{ fmtDateTime(e.date) }}</span>
                </div>
                <p *ngIf="e.observations">{{ e.observations }}</p>
                <div class="timeline-meta">
                  <span *ngIf="e.user"><mat-icon>person</mat-icon> {{ e.user }}</span>
                  <span *ngIf="e.origin"><mat-icon>integration_instructions</mat-icon> {{ e.origin }}</span>
                </div>
              </div>
            </div>
          </mat-tab>

          <mat-tab label="IA & Insights">
            <div class="tab-content">
              <div class="state-msg" *ngIf="loading.insights">Carregando...</div>
              <div class="state-msg error" *ngIf="errors.insights">{{ errors.insights }}</div>

              <div class="empty-state" *ngIf="!loading.insights && !errors.insights && !ai">
                <mat-icon>psychology</mat-icon>
                <p>Ainda não há análise de IA para este BL.</p>
                <p class="hint">A geração consome créditos de IA da sua empresa.</p>
                <button mat-raised-button color="primary" (click)="gerarInsights()" [disabled]="busy">
                  <mat-icon>auto_awesome</mat-icon> Gerar análise com IA
                </button>
              </div>

              <div *ngIf="ai as a">
                <div class="insights-meta">
                  <span *ngIf="a.model">Modelo: {{ a.model }}</span>
                  <span *ngIf="a.generatedAt"> · Gerado em {{ fmtDateTime(a.generatedAt) }}</span>
                  <span *ngIf="a.cached"> · resultado em cache</span>
                  <button mat-stroked-button (click)="gerarInsights()" [disabled]="busy" class="reanalisar">
                    <mat-icon>refresh</mat-icon> Reanalisar
                  </button>
                </div>
                <div class="hint">A reanálise consome créditos de IA.</div>
                <div class="detail-grid">
                  <div class="detail-item"><span class="label">Score de Conformidade</span><span class="value">{{ a.complianceScore }}%</span></div>
                </div>

                <div class="ai-block" *ngIf="a.alerts?.length">
                  <h4><mat-icon>warning</mat-icon> Alertas</h4>
                  <div class="alert-item" *ngFor="let al of a.alerts">
                    <span class="severity-badge" [ngClass]="'severity-' + severityColor(al.severity)">{{ al.severity }}</span>
                    <span>{{ al.message }}</span>
                  </div>
                </div>

                <div class="ai-block" *ngIf="a.suggestions?.length">
                  <h4><mat-icon>lightbulb</mat-icon> Sugestões IA</h4>
                  <div class="suggestion-item" *ngFor="let s of a.suggestions">
                    <strong>{{ s.suggestion }}</strong>
                    <p>{{ s.reason }}</p>
                    <div class="suggestion-meta">
                      <span *ngIf="s.source">Fonte: {{ s.source }}</span>
                      <span *ngIf="s.field">Campo: {{ s.field }}</span>
                      <span *ngIf="s.impact">Impacto: {{ s.impact }}</span>
                      <span>{{ s.confidence }}% confiança</span>
                    </div>
                  </div>
                </div>

                <div class="ai-block" *ngIf="a.executiveSummary">
                  <h4><mat-icon>summarize</mat-icon> Resumo Executivo</h4>
                  <p>{{ a.executiveSummary }}</p>
                </div>
              </div>
            </div>
          </mat-tab>
        </mat-tab-group>
      </mat-dialog-content>
    </div>
  `,
  styleUrls: ['./bl-detail-dialog.component.scss']
})
export class BlDetailDialogComponent implements OnInit {
  private readonly svc = inject(BILLS_OF_LADING_SERVICE);
  private readonly dialog = inject(MatDialog);
  private readonly dialogRef = inject(MatDialogRef<BlDetailDialogComponent, string>);
  private readonly snack = inject(MatSnackBar);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly data = inject<BlDetailDialogData>(MAT_DIALOG_DATA);

  bl: BillOfLading = this.data.bl;
  options = this.data.options;
  changed = false;
  busy = false;

  relatedColumns = ['documentType', 'documentNumber', 'status'];

  validacoes: BLValidation[] = [];
  timeline: BLTimelineEvent[] = [];
  documentos: BLDocument[] = [];
  ai: BLAIInsights | null = null;
  ocr: BLOcr | null = null;
  selecionadas = new Set<string>();

  loading = { validacoes: false, timeline: false, documentos: false, insights: false };
  errors = { validacoes: '', timeline: '', documentos: '', insights: '' };

  fmtDate = fmtDate; fmtDateTime = fmtDateTime; fmtNum = fmtNum; severityColor = severityColor;

  get editavel(): boolean { return podeEditar(this.bl.status); }
  get proximos(): BLStatus[] { return statusPermitidos(this.bl.status, this.bl.type); }
  get arquivo(): BLDocument | null { return this.documentos.find((d) => this.isArquivo(d)) ?? null; }
  get relacionados(): BLDocument[] { return this.documentos.filter((d) => !this.isArquivo(d)); }
  get validacoesBasicas(): BLValidation[] { return this.validacoes.filter((v) => !this.cruzada(v)); }
  get validacoesCruzadas(): BLValidation[] { return this.validacoes.filter((v) => this.cruzada(v)); }

  /** Conferência cruzada: checks X × invoice/packing list/DU-E e vínculos. */
  private cruzada(v: BLValidation): boolean {
    return !!v.crossCheck || v.checkName.includes('×') || /v[íi]nculo/i.test(v.checkName);
  }

  private isArquivo(d: BLDocument): boolean {
    return (d.kind ?? '').toUpperCase().startsWith('ARQUIVO') || (!!d.mime && !d.documentNumber);
  }

  ngOnInit(): void {
    this.carregarAbas();
    this.carregarInsights();
  }

  statusLabel(s: BLStatus): string {
    return (s === this.bl.status ? this.bl.statusLabel : undefined)
      ?? this.options?.status.find((o) => o.value === s)?.label ?? STATUS_FALLBACK_LABEL[s] ?? s;
  }
  typeLabel(b: BillOfLading): string {
    return b.typeLabel ?? this.options?.tipos.find((o) => o.value === b.type)?.label ?? TYPE_FALLBACK_LABEL[b.type] ?? b.type;
  }
  acaoLabel(s: BLStatus): string {
    switch (s) {
      case 'ISSUED': return 'Emitir';
      case 'SURRENDERED': return 'Surrender';
      case 'RELEASED': return 'Liberar';
      default: return this.statusLabel(s);
    }
  }
  scoreClass(score: number): string {
    const c = scoreColor(score);
    return c === 'green' ? 'score--success' : c === 'yellow' ? 'score--warning' : 'score--danger';
  }
  validationColor(s: string): string { return s === 'pass' ? 'green' : s === 'fail' ? 'red' : 'orange'; }
  validationIcon(s: string): string { return s === 'pass' ? 'check_circle' : s === 'fail' ? 'cancel' : 'warning'; }

  private carregarAbas(): void {
    const id = this.bl.id;
    this.carregar('validacoes', this.svc.validacoes(id), (r) => (this.validacoes = r), 'Erro ao carregar validações.');
    this.carregar('timeline', this.svc.timeline(id), (r) => (this.timeline = r), 'Erro ao carregar a timeline.');
    this.carregarDocumentos();
  }

  private carregarDocumentos(): void {
    this.carregar('documentos', this.svc.documentos(this.bl.id), (r) => {
      this.documentos = r;
      if (!this.ocr && this.arquivo?.ocrSummary) this.ocr = this.arquivo.ocrSummary;
    }, 'Erro ao carregar documentos.');
  }

  private carregar<T>(key: keyof BlDetailDialogComponent['loading'], obs: Observable<T>,
                      set: (r: T) => void, msg: string): void {
    this.loading[key] = true;
    this.errors[key] = '';
    obs.subscribe({
      next: (r) => { set(r); this.loading[key] = false; this.cdr.markForCheck(); },
      error: (err) => { this.errors[key] = apiErrorMessage(err, msg); this.loading[key] = false; this.cdr.markForCheck(); }
    });
  }

  private carregarInsights(): void {
    this.loading.insights = true;
    this.errors.insights = '';
    this.svc.insights(this.bl.id).subscribe({
      next: (r) => { this.ai = r; this.loading.insights = false; this.cdr.markForCheck(); },
      error: (err: HttpErrorResponse) => {
        this.loading.insights = false;
        if (err?.status === 404) this.ai = null;
        else this.errors.insights = apiErrorMessage(err, 'Erro ao carregar a análise de IA.');
        this.cdr.markForCheck();
      }
    });
  }

  private atualizar(b: BillOfLading): void {
    this.bl = b;
    this.changed = true;
    this.carregarAbas();
  }

  private run<T>(obs: Observable<T>, ok: (r: T) => void, msg: string): void {
    this.busy = true;
    obs.subscribe({
      next: (r) => { this.busy = false; ok(r); this.cdr.markForCheck(); },
      error: (err) => {
        this.busy = false;
        this.snack.open(apiErrorMessage(err, msg), 'Fechar', { duration: 5000 });
        this.cdr.markForCheck();
      }
    });
  }

  validar(): void {
    this.run(this.svc.validar(this.bl.id), (b) => {
      this.atualizar(b);
      this.snack.open('BL validado.', 'Fechar', { duration: 3000 });
    }, 'Erro ao validar o BL.');
  }

  mudarStatus(status: BLStatus): void {
    this.run(this.svc.mudarStatus(this.bl.id, { status }), (b) => {
      this.atualizar(b);
      this.snack.open(`Status alterado para ${this.statusLabel(b.status)}.`, 'Fechar', { duration: 3000 });
    }, 'Erro ao alterar o status.');
  }

  baixarPdf(): void {
    this.run(this.svc.pdf(this.bl.id), (d) => saveBlob(d), 'Erro ao gerar o PDF.');
  }

  editar(): void {
    this.dialog.open(BlFormDialogComponent, {
      width: '1000px', maxWidth: '95vw', maxHeight: '92vh', autoFocus: false,
      panelClass: 'bl-form-dialog-panel',
      data: { bl: this.bl, options: this.options } as BlFormDialogData
    }).afterClosed().subscribe((b: BillOfLading | undefined) => {
      if (b) {
        this.atualizar(b);
        this.snack.open('BL atualizado.', 'Fechar', { duration: 3000 });
      }
    });
  }

  // --- Arquivo e OCR ---
  onFile(ev: Event): void {
    const input = ev.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    if (!MIMES.includes(file.type)) {
      this.snack.open('Formato inválido. Envie PDF, PNG ou JPEG.', 'Fechar', { duration: 5000 });
      return;
    }
    if (file.size > MAX_BYTES) {
      this.snack.open('O arquivo excede 15 MB.', 'Fechar', { duration: 5000 });
      return;
    }
    this.run(this.svc.enviarArquivo(this.bl.id, file), (r) => {
      this.ocr = r.ocr;
      this.selecionadas = new Set((r.ocr?.sugestoes ?? []).map((s) => s.campo));
      this.changed = true;
      this.carregarDocumentos();
      this.snack.open('Arquivo enviado.', 'Fechar', { duration: 3000 });
    }, 'Erro ao enviar o arquivo.');
  }

  toggleSugestao(campo: string, on: boolean): void {
    if (on) this.selecionadas.add(campo); else this.selecionadas.delete(campo);
  }

  aplicarSugestoes(): void {
    this.run(this.svc.aplicarSugestoes(this.bl.id, [...this.selecionadas]), (b) => {
      this.ocr = null;
      this.selecionadas.clear();
      this.atualizar(b);
      this.snack.open('Sugestões aplicadas.', 'Fechar', { duration: 3000 });
    }, 'Erro ao aplicar as sugestões.');
  }

  baixarArquivo(): void {
    this.run(this.svc.baixarArquivo(this.bl.id), (d) => saveBlob(d), 'Erro ao baixar o arquivo.');
  }

  // --- IA ---
  gerarInsights(): void {
    this.run(this.svc.gerarInsights(this.bl.id), (r) => {
      this.ai = r;
      this.errors.insights = '';
    }, 'Erro ao gerar a análise de IA.');
  }

  fechar(): void {
    this.dialogRef.close(this.changed ? 'refresh' : undefined);
  }
}
