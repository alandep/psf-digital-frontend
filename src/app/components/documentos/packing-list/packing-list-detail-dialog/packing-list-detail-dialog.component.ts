import { ChangeDetectorRef, Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule, ReactiveFormsModule } from '@angular/forms';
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

import { PACKING_LISTS_SERVICE } from '../../../../services/packing-lists/packing-lists-service.token';
import { LOGISTICS_SERVICE } from '../../../../services/logistics/logistics-service.token';
import { apiErrorMessage } from '../../../../services/finance/finance-utils';
import { RefOption } from '../../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import {
  PackingList, PackingListAIInsights, PackingListDocument, PackingListItem, PackingListOcr, PackingListOptions,
  PackingListStatus, PackingListTimelineEvent, PackingListValidation
} from '../../../../../types/packing-list';
import {
  PROXIMO_STATUS, STATUS_FALLBACK_LABEL, fmtDate, fmtDateTime, fmtWeight, podeEditar, saveBlob, scoreColor,
  severityColor, statusClass
} from '../packing-list-utils';
import {
  PackingListFormDialogComponent, PackingListFormDialogData
} from '../packing-list-form-dialog/packing-list-form-dialog.component';

export interface PackingListDetailDialogData {
  item: PackingList;
  options: PackingListOptions | null;
}

const MAX_BYTES = 15 * 1024 * 1024;
const MIMES = ['application/pdf', 'image/png', 'image/jpeg'];

@Component({
  selector: 'app-packing-list-detail-dialog',
  standalone: true,
  imports: [
    CommonModule, FormsModule, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatIconModule, MatTableModule,
    MatTabsModule, MatTooltipModule, MatCheckboxModule, MatProgressBarModule, MatSnackBarModule,
    RefAutocompleteComponent
  ],
  template: `
    <div class="pl-detail-dialog">
      <div class="dialog-hero">
        <div class="hero-title">
          <mat-icon class="hero-icon">inventory_2</mat-icon>
          <div class="hero-text">
            <h2>{{ item.packingListNumber }}</h2>
            <div class="hero-badges">
              <span class="status-chip" [ngClass]="statusClass(item.status)">{{ statusLabel(item.status) }}</span>
            </div>
          </div>
        </div>
        <div class="hero-actions">
          <button mat-raised-button (click)="editar()" [disabled]="busy || !editavel" class="hero-raised-btn"
                  [matTooltip]="editavel ? '' : 'Packing list não pode mais ser editada'">
            <mat-icon>edit</mat-icon> Editar
          </button>
          <button mat-raised-button color="primary" (click)="validar()" [disabled]="busy || !editavel">
            <mat-icon>fact_check</mat-icon> Validar
          </button>
          <button mat-raised-button class="hero-raised-btn" *ngIf="proximo" (click)="avancar()" [disabled]="busy">
            <mat-icon>arrow_forward</mat-icon> {{ proximoLabel }}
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

      <div class="embarque-bar" *ngIf="vinculando">
        <app-ref-autocomplete label="Embarque" [(ngModel)]="embarqueId" [options]="embarques" [loading]="loadingEmbarques"
                              placeholder="Buscar embarque..."></app-ref-autocomplete>
        <button mat-raised-button color="primary" (click)="confirmarVinculo()" [disabled]="busy || !embarqueId">
          <mat-icon>link</mat-icon> Vincular
        </button>
        <button mat-button (click)="vinculando = false">Cancelar</button>
      </div>
      <div class="state-msg error embarque-error" *ngIf="errors.embarques">{{ errors.embarques }}</div>

      <mat-dialog-content class="dialog-body">
        <mat-tab-group>
          <mat-tab label="Informações Gerais">
            <div class="tab-content">
              <div class="detail-section">
                <h4>Informações Gerais</h4>
                <div class="detail-grid">
                  <div class="detail-item"><span class="label">Invoice Vinculada</span><span class="value">{{ item.linkedInvoice || '-' }}</span></div>
                  <div class="detail-item"><span class="label">Exportador</span><span class="value">{{ item.exporter || '-' }}</span></div>
                  <div class="detail-item"><span class="label">Comprador</span><span class="value">{{ item.buyer || '-' }}<ng-container *ngIf="item.buyerCountry"> ({{ item.buyerCountry }})</ng-container></span></div>
                  <div class="detail-item"><span class="label">Porto Origem</span><span class="value">{{ item.portOrigin || '-' }}</span></div>
                  <div class="detail-item"><span class="label">Porto Destino</span><span class="value">{{ item.portDestination || '-' }}</span></div>
                  <div class="detail-item"><span class="label">Status</span>
                    <span class="status-chip" [ngClass]="statusClass(item.status)">{{ statusLabel(item.status) }}</span></div>
                  <div class="detail-item"><span class="label">Data de Emissão</span><span class="value">{{ fmtDate(item.issueDate) }}</span></div>
                  <div class="detail-item"><span class="label">Versão</span><span class="value">v{{ item.version }}</span></div>
                  <div class="detail-item"><span class="label">Criado por</span><span class="value">{{ item.createdBy || '-' }}</span></div>
                </div>
                <p class="obs" *ngIf="item.observations"><strong>Observações:</strong> {{ item.observations }}</p>
              </div>

              <div class="detail-section">
                <h4>Resumo de Pesos</h4>
                <div class="weight-summary">
                  <div class="weight-item"><span class="label">Peso Bruto Total</span><span class="value">{{ fmtWeight(item.totalGrossWeight) }}</span></div>
                  <div class="weight-item"><span class="label">Peso Líquido Total</span><span class="value">{{ fmtWeight(item.totalNetWeight) }}</span></div>
                  <div class="weight-item"><span class="label">Total Volumes</span><span class="value">{{ item.totalPackages }}</span></div>
                  <div class="weight-item"><span class="label">Discrepância Peso</span>
                    <span class="value" [ngClass]="discrepancyClass(item.weightDiscrepancyPercent)">
                      {{ item.weightDiscrepancyPercent | number:'1.2-2' }}%
                    </span></div>
                </div>
                <div class="weight-summary weight-summary--secondary">
                  <div class="weight-item"><span class="label">Peso Bruto da Invoice</span><span class="value">{{ fmtWeight(item.invoiceGrossWeight) }}</span></div>
                  <div class="weight-item"><span class="label">Peso Líquido da Invoice</span><span class="value">{{ fmtWeight(item.invoiceNetWeight) }}</span></div>
                  <div class="weight-item"><span class="label">Volume Total</span><span class="value">{{ item.totalVolume | number:'1.0-3' }} m³</span></div>
                </div>
              </div>

              <div class="detail-section">
                <h4>Score de Completude</h4>
                <div class="score-section">
                  <mat-progress-bar mode="determinate" [value]="item.completenessScore"
                                    [color]="item.completenessScore >= 80 ? 'primary' : 'warn'"></mat-progress-bar>
                  <span class="score-value" [ngClass]="scoreClass(item.completenessScore)">{{ item.completenessScore }}%</span>
                </div>
              </div>

              <div class="detail-section" *ngIf="item.linkedEmbarqueNumber">
                <h4>Embarque Vinculado</h4>
                <p class="linked-embarque">{{ item.linkedEmbarqueNumber }}</p>
              </div>
            </div>
          </mat-tab>

          <mat-tab label="Itens">
            <div class="tab-content">
              <div class="state-msg" *ngIf="loading.itens">Carregando...</div>
              <div class="state-msg error" *ngIf="errors.itens">{{ errors.itens }}</div>
              <div class="empty-state" *ngIf="!loading.itens && !errors.itens && itens.length === 0">
                <mat-icon>info</mat-icon><p>Nenhum item cadastrado. Use "Editar" para adicionar.</p>
              </div>
              <div class="table-wrap" *ngIf="itens.length > 0">
                <table mat-table [dataSource]="itens" class="items-table">
                  <ng-container matColumnDef="productName">
                    <th mat-header-cell *matHeaderCellDef>Produto</th>
                    <td mat-cell *matCellDef="let p"><strong>{{ p.productName || '-' }}</strong><br><small>{{ p.description }}</small></td>
                  </ng-container>
                  <ng-container matColumnDef="ncm">
                    <th mat-header-cell *matHeaderCellDef>NCM</th>
                    <td mat-cell *matCellDef="let p">{{ p.ncm || '-' }}</td>
                  </ng-container>
                  <ng-container matColumnDef="quantity">
                    <th mat-header-cell *matHeaderCellDef>Qtd</th>
                    <td mat-cell *matCellDef="let p">{{ p.quantity }} {{ p.unit }}</td>
                  </ng-container>
                  <ng-container matColumnDef="package">
                    <th mat-header-cell *matHeaderCellDef>Embalagem</th>
                    <td mat-cell *matCellDef="let p">{{ p.packageCount }} × {{ p.packageTypeLabel || p.packageType || '-' }}</td>
                  </ng-container>
                  <ng-container matColumnDef="dimensions">
                    <th mat-header-cell *matHeaderCellDef>Dimensões / Marcas</th>
                    <td mat-cell *matCellDef="let p">{{ p.dimensions || '-' }}<br><small>{{ p.marks }}</small></td>
                  </ng-container>
                  <ng-container matColumnDef="netWeight">
                    <th mat-header-cell *matHeaderCellDef>Peso Líq. (kg)</th>
                    <td mat-cell *matCellDef="let p">{{ p.netWeight | number:'1.0-3' }}</td>
                  </ng-container>
                  <ng-container matColumnDef="grossWeight">
                    <th mat-header-cell *matHeaderCellDef>Peso Bruto (kg)</th>
                    <td mat-cell *matCellDef="let p">{{ p.grossWeight | number:'1.0-3' }}</td>
                  </ng-container>
                  <tr mat-header-row *matHeaderRowDef="itemColumns"></tr>
                  <tr mat-row *matRowDef="let row; columns: itemColumns;"></tr>
                </table>
              </div>
            </div>
          </mat-tab>

          <mat-tab label="Documentos">
            <div class="tab-content">
              <h4 class="section-title">Arquivo da packing list</h4>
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
              <div class="validation-item" *ngFor="let v of validacoes" [ngClass]="'validation-' + validationColor(v.status)">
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
                <p>Ainda não há análise de IA para esta packing list.</p>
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
                <div class="weight-summary weight-summary--secondary">
                  <div class="weight-item"><span class="label">Completude</span><span class="value">{{ a.completenessScore }}%</span></div>
                  <div class="weight-item"><span class="label">Discrepância de Peso</span>
                    <span class="value" [ngClass]="discrepancyClass(a.weightDiscrepancyPercent)">{{ a.weightDiscrepancyPercent | number:'1.2-2' }}%</span></div>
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
  styleUrls: ['./packing-list-detail-dialog.component.scss']
})
export class PackingListDetailDialogComponent implements OnInit {
  private readonly svc = inject(PACKING_LISTS_SERVICE);
  private readonly logistics = inject(LOGISTICS_SERVICE);
  private readonly dialog = inject(MatDialog);
  private readonly dialogRef = inject(MatDialogRef<PackingListDetailDialogComponent, string>);
  private readonly snack = inject(MatSnackBar);
  private readonly cdr = inject(ChangeDetectorRef);
  private readonly data = inject<PackingListDetailDialogData>(MAT_DIALOG_DATA);

  item: PackingList = this.data.item;
  options = this.data.options;
  changed = false;
  busy = false;

  itemColumns = ['productName', 'ncm', 'quantity', 'package', 'dimensions', 'netWeight', 'grossWeight'];
  relatedColumns = ['documentType', 'documentNumber', 'status'];

  itens: PackingListItem[] = [];
  validacoes: PackingListValidation[] = [];
  timeline: PackingListTimelineEvent[] = [];
  documentos: PackingListDocument[] = [];
  ai: PackingListAIInsights | null = null;
  ocr: PackingListOcr | null = null;
  selecionadas = new Set<string>();

  embarques: RefOption[] = [];
  embarqueId = '';
  vinculando = false;
  loadingEmbarques = false;

  loading = { itens: false, validacoes: false, timeline: false, documentos: false, insights: false };
  errors = { itens: '', validacoes: '', timeline: '', documentos: '', insights: '', embarques: '' };

  fmtDate = fmtDate; fmtDateTime = fmtDateTime; fmtWeight = fmtWeight; statusClass = statusClass;
  severityColor = severityColor;

  get editavel(): boolean { return podeEditar(this.item.status); }
  get proximo(): PackingListStatus | null { return PROXIMO_STATUS[this.item.status] ?? null; }
  get proximoLabel(): string {
    switch (this.proximo) {
      case 'PENDENTE_VALIDACAO': return 'Enviar para validação';
      case 'APROVADO': return 'Aprovar';
      case 'VINCULADO_EMBARQUE': return 'Vincular a embarque';
      case 'FINALIZADO': return 'Finalizar';
      default: return '';
    }
  }
  get arquivo(): PackingListDocument | null { return this.documentos.find((d) => this.isArquivo(d)) ?? null; }
  get relacionados(): PackingListDocument[] { return this.documentos.filter((d) => !this.isArquivo(d)); }

  private isArquivo(d: PackingListDocument): boolean {
    return (d.kind ?? '').toUpperCase().startsWith('ARQUIVO') || (!!d.mime && !d.documentNumber);
  }

  ngOnInit(): void {
    this.carregarAbas();
    this.carregarInsights();
  }

  statusLabel(s: PackingListStatus): string {
    return (s === this.item.status ? this.item.statusLabel : undefined)
      ?? this.options?.status.find((o) => o.value === s)?.label ?? STATUS_FALLBACK_LABEL[s] ?? s;
  }
  scoreClass(score: number): string {
    const c = scoreColor(score);
    return c === 'green' ? 'score--success' : c === 'orange' || c === 'yellow' ? 'score--warning' : 'score--danger';
  }
  /** ≤ 1% ok, ≤ 3% atenção, > 3% falha (contrato seção 3). */
  discrepancyClass(p: number): string {
    return p > 3 ? 'value--danger' : p > 1 ? 'value--warning' : 'value--success';
  }
  validationColor(s: string): string { return s === 'pass' ? 'green' : s === 'fail' ? 'red' : 'orange'; }
  validationIcon(s: string): string { return s === 'pass' ? 'check_circle' : s === 'fail' ? 'cancel' : 'warning'; }

  private carregarAbas(): void {
    const id = this.item.id;
    this.carregar('itens', this.svc.itens(id), (r) => (this.itens = r), 'Erro ao carregar os itens.');
    this.carregar('validacoes', this.svc.validacoes(id), (r) => (this.validacoes = r), 'Erro ao carregar validações.');
    this.carregar('timeline', this.svc.timeline(id), (r) => (this.timeline = r), 'Erro ao carregar a timeline.');
    this.carregarDocumentos();
  }

  private carregarDocumentos(): void {
    this.carregar('documentos', this.svc.documentos(this.item.id), (r) => {
      this.documentos = r;
      if (!this.ocr && this.arquivo?.ocrSummary) this.ocr = this.arquivo.ocrSummary;
    }, 'Erro ao carregar documentos.');
  }

  private carregar<T>(key: keyof PackingListDetailDialogComponent['loading'], obs: Observable<T>,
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
    this.svc.insights(this.item.id).subscribe({
      next: (r) => { this.ai = r; this.loading.insights = false; },
      error: (err: HttpErrorResponse) => {
        this.loading.insights = false;
        if (err?.status === 404) this.ai = null;
        else this.errors.insights = apiErrorMessage(err, 'Erro ao carregar a análise de IA.');
      }
    });
  }

  private atualizar(p: PackingList): void {
    this.item = p;
    this.changed = true;
    this.carregarAbas();
  }

  private run<T>(obs: Observable<T>, ok: (r: T) => void, msg: string): void {
    this.busy = true;
    obs.subscribe({
      next: (r) => { this.busy = false; ok(r); },
      error: (err) => { this.busy = false; this.snack.open(apiErrorMessage(err, msg), 'Fechar', { duration: 5000 }); }
    });
  }

  validar(): void {
    this.run(this.svc.validar(this.item.id), (p) => {
      this.atualizar(p);
      this.snack.open('Packing list validada.', 'Fechar', { duration: 3000 });
    }, 'Erro ao validar a packing list.');
  }

  avancar(): void {
    const prox = this.proximo;
    if (!prox) return;
    if (prox === 'VINCULADO_EMBARQUE') {
      this.abrirVinculo();
      return;
    }
    this.mudarStatus(prox);
  }

  private mudarStatus(status: PackingListStatus, embarqueId?: string): void {
    this.run(this.svc.mudarStatus(this.item.id, { status, embarqueId }), (p) => {
      this.vinculando = false;
      this.atualizar(p);
      this.snack.open(`Status alterado para ${this.statusLabel(p.status)}.`, 'Fechar', { duration: 3000 });
    }, 'Erro ao alterar o status.');
  }

  private abrirVinculo(): void {
    this.vinculando = true;
    this.embarqueId = '';
    if (this.embarques.length > 0) return;
    this.loadingEmbarques = true;
    this.errors.embarques = '';
    this.logistics.getEmbarques().subscribe({
      next: (list) => {
        this.embarques = list.map((e) => ({ value: e.shipment_id, nome: e.shipment_number, codigo: e.importer_name || null }));
        this.loadingEmbarques = false;
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.errors.embarques = apiErrorMessage(err, 'Erro ao carregar os embarques.');
        this.loadingEmbarques = false;
        this.cdr.markForCheck();
      }
    });
  }

  confirmarVinculo(): void {
    if (this.embarqueId) this.mudarStatus('VINCULADO_EMBARQUE', this.embarqueId);
  }

  baixarPdf(): void {
    this.run(this.svc.pdf(this.item.id), (d) => saveBlob(d), 'Erro ao gerar o PDF.');
  }

  editar(): void {
    this.dialog.open(PackingListFormDialogComponent, {
      width: '1100px', maxWidth: '95vw', maxHeight: '92vh', autoFocus: false,
      data: { item: this.item, options: this.options } as PackingListFormDialogData
    }).afterClosed().subscribe((p: PackingList | undefined) => {
      if (p) {
        this.atualizar(p);
        this.snack.open('Packing list atualizada.', 'Fechar', { duration: 3000 });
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
    this.run(this.svc.enviarArquivo(this.item.id, file), (r) => {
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
    this.run(this.svc.aplicarSugestoes(this.item.id, [...this.selecionadas]), (p) => {
      this.ocr = null;
      this.selecionadas.clear();
      this.atualizar(p);
      this.snack.open('Sugestões aplicadas.', 'Fechar', { duration: 3000 });
    }, 'Erro ao aplicar as sugestões.');
  }

  baixarArquivo(): void {
    this.run(this.svc.baixarArquivo(this.item.id), (d) => saveBlob(d), 'Erro ao baixar o arquivo.');
  }

  // --- IA ---
  gerarInsights(): void {
    this.run(this.svc.gerarInsights(this.item.id), (r) => {
      this.ai = r;
      this.errors.insights = '';
    }, 'Erro ao gerar a análise de IA.');
  }

  fechar(): void {
    this.dialogRef.close(this.changed ? 'refresh' : undefined);
  }
}
