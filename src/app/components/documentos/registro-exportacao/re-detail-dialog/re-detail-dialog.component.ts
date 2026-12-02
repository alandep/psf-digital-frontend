import { Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule, DatePipe, DecimalPipe } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Subject, takeUntil } from 'rxjs';

import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';

import { RE_SERVICE } from '../../../../services/re/re-service.token';
import { REFERENCIAS_SERVICE } from '../../../../services/referencias/referencias-service.token';
import { RefOption, refLabel } from '../../../../services/referencias/referencias.types';
import { apiErrorMessage } from '../../../../services/finance/finance-utils';
import { cnpjValidator } from '../../../../shared/validators/br-document.validators';
import { InputMaskDirective } from '../../../../shared/directives/input-mask.directive';
import { RefAutocompleteComponent } from '../../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { RefSelectComponent } from '../../../../shared/components/ref-autocomplete/ref-select.component';
import {
  REAIInsights, REDivergence, REDocument, REProduct, REStatus, RETimelineEvent, REWriteRequest, RegistroExportacao
} from '../../../../../types/registro-exportacao';
import { reScoreColor, reStatusColor, reStatusIcon } from './../re-utils';

export interface ReDetailDialogData {
  re: RegistroExportacao;
  statuses: { value: REStatus; label: string }[];
}

@Component({
  selector: 'app-re-detail-dialog',
  standalone: true,
  imports: [
    CommonModule, ReactiveFormsModule, DatePipe, DecimalPipe, MatDialogModule, MatButtonModule, MatIconModule,
    MatTableModule, MatTabsModule, MatTooltipModule, MatFormFieldModule, MatInputModule, MatProgressBarModule,
    MatSnackBarModule, InputMaskDirective, RefAutocompleteComponent, RefSelectComponent
  ],
  template: `
    <div class="re-detail-dialog">
      <div class="dialog-hero">
        <div class="hero-title">
          <mat-icon class="hero-icon">receipt_long</mat-icon>
          <div class="hero-text">
            <h2>{{ re.reNumber }}</h2>
            <span class="status-chip" [ngClass]="'status-' + statusColor(re.status)">
              <mat-icon class="chip-icon">{{ statusIcon(re.status) }}</mat-icon>
              {{ re.statusLabel || re.status }}
            </span>
          </div>
        </div>
        <div class="hero-actions">
          <button mat-stroked-button class="hero-light" (click)="validar()" [disabled]="busy || !canEdit">
            <mat-icon>fact_check</mat-icon> Validar
          </button>
          <button mat-raised-button color="accent" (click)="converter()" [disabled]="busy || !canConvert"
                  [matTooltip]="canConvert ? 'Converter para DU-E' : 'Disponível apenas para RE validado e sem vínculo'">
            <mat-icon>swap_horiz</mat-icon> Converter
          </button>
          <button mat-icon-button (click)="close()" matTooltip="Fechar" class="hero-btn">
            <mat-icon>close</mat-icon>
          </button>
        </div>
      </div>
      @if (busy) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }

      <mat-dialog-content class="dialog-body">
        <mat-tab-group animationDuration="200ms">

          <mat-tab label="Dados Gerais">
            <div class="tab-content">
              @if (conflict) {
                <div class="inline-alert" role="alert">
                  <mat-icon>warning</mat-icon>
                  <span>Este RE foi alterado por outra pessoa. Recarregue para ver a versão atual.</span>
                  <button mat-button color="primary" type="button" (click)="reload()">Recarregar</button>
                </div>
              }
              @if (saveError) { <p class="error-text" role="alert">{{ saveError }}</p> }

              @if (!editing) {
                <div class="info-grid">
                  @for (f of readFields(); track f.label) {
                    <div class="info-item"><span class="info-label">{{ f.label }}</span><span class="info-value">{{ f.value || '-' }}</span></div>
                  }
                </div>
                <div class="validate-action">
                  <button mat-stroked-button color="primary" (click)="startEdit()" [disabled]="!canEdit">
                    <mat-icon>edit</mat-icon> Editar
                  </button>
                </div>
              } @else {
                <form [formGroup]="form" (ngSubmit)="save()">
                  <div class="edit-grid">
                    <mat-form-field appearance="outline">
                      <mat-label>Número do RE</mat-label>
                      <input matInput formControlName="reNumber" maxlength="30">
                    </mat-form-field>
                    <mat-form-field appearance="outline">
                      <mat-label>Exportador</mat-label>
                      <input matInput formControlName="exporterName" required maxlength="120">
                    </mat-form-field>
                    <mat-form-field appearance="outline">
                      <mat-label>CNPJ do exportador</mat-label>
                      <input matInput appMask="cnpj" inputmode="numeric" formControlName="exporterCnpj" required>
                      @if (form.controls['exporterCnpj'].hasError('cnpj')) { <mat-error>CNPJ inválido</mat-error> }
                    </mat-form-field>
                    <app-ref-autocomplete label="Cliente (importador)" formControlName="clientName" [required]="true"
                                          [options]="clientes" [loading]="loadingRefs"></app-ref-autocomplete>
                    <app-ref-autocomplete label="País destino" formControlName="destinationCountry" [required]="true"
                                          [options]="paises" [loading]="loadingRefs"></app-ref-autocomplete>
                    <app-ref-autocomplete label="Porto de origem" formControlName="portOrigin" [required]="true"
                                          [options]="portos" [loading]="loadingRefs"></app-ref-autocomplete>
                    <app-ref-select label="Incoterm" formControlName="incoterm" [required]="true" [options]="incoterms"></app-ref-select>
                    <app-ref-select label="Modal de transporte" formControlName="transportMode" [required]="true" [options]="modais"></app-ref-select>
                    <app-ref-select label="Moeda" formControlName="currency" [required]="true" [options]="moedas"></app-ref-select>
                    <mat-form-field appearance="outline">
                      <mat-label>Valor total</mat-label>
                      <input matInput type="number" min="0" step="0.01" formControlName="totalValue" required>
                    </mat-form-field>
                    <mat-form-field appearance="outline">
                      <mat-label>Natureza da operação</mat-label>
                      <input matInput formControlName="operationNature" maxlength="80">
                    </mat-form-field>
                    <mat-form-field appearance="outline">
                      <mat-label>Data original</mat-label>
                      <input matInput type="date" formControlName="originalDate">
                    </mat-form-field>
                  </div>
                  <div class="validate-action">
                    <button mat-button type="button" (click)="cancelEdit()" [disabled]="saving">Cancelar</button>
                    <button mat-raised-button color="primary" type="submit" [disabled]="saving">
                      <mat-icon>save</mat-icon> Salvar
                    </button>
                  </div>
                </form>
              }
            </div>
          </mat-tab>

          <mat-tab label="Produtos">
            <div class="tab-content">
              @if (loadingTabs) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
              @if (tabError) { <p class="error-text" role="alert">{{ tabError }}</p> }
              @if (!loadingTabs && itens.length === 0 && !tabError) {
                <div class="empty-state"><mat-icon>inventory_2</mat-icon><p>Nenhum item neste RE</p></div>
              }
              @if (itens.length) {
                <table mat-table [dataSource]="itens" class="products-table">
                  <ng-container matColumnDef="productName"><th mat-header-cell *matHeaderCellDef>Produto</th><td mat-cell *matCellDef="let p">{{ p.productName }}</td></ng-container>
                  <ng-container matColumnDef="ncm"><th mat-header-cell *matHeaderCellDef>NCM</th><td mat-cell *matCellDef="let p">{{ p.ncm }}</td></ng-container>
                  <ng-container matColumnDef="quantity"><th mat-header-cell *matHeaderCellDef>Qtd.</th><td mat-cell *matCellDef="let p">{{ p.quantity | number:'1.0-3':'pt-BR' }} {{ p.unit }}</td></ng-container>
                  <ng-container matColumnDef="value"><th mat-header-cell *matHeaderCellDef>Valor</th><td mat-cell *matCellDef="let p">{{ p.value | number:'1.2-2':'pt-BR' }}</td></ng-container>
                  <ng-container matColumnDef="netWeightKg"><th mat-header-cell *matHeaderCellDef>Peso líq. (kg)</th><td mat-cell *matCellDef="let p">{{ p.netWeightKg | number:'1.0-3':'pt-BR' }}</td></ng-container>
                  <ng-container matColumnDef="grossWeightKg"><th mat-header-cell *matHeaderCellDef>Peso bruto (kg)</th><td mat-cell *matCellDef="let p">{{ p.grossWeightKg | number:'1.0-3':'pt-BR' }}</td></ng-container>
                  <ng-container matColumnDef="lot"><th mat-header-cell *matHeaderCellDef>Lote</th><td mat-cell *matCellDef="let p">{{ p.lot || '-' }}</td></ng-container>
                  <tr mat-header-row *matHeaderRowDef="productCols"></tr>
                  <tr mat-row *matRowDef="let r; columns: productCols"></tr>
                </table>
              }
            </div>
          </mat-tab>

          <mat-tab label="Documentos">
            <div class="tab-content">
              @if (!loadingTabs && documentos.length === 0 && !tabError) {
                <div class="empty-state"><mat-icon>folder_open</mat-icon><p>Nenhum documento vinculado</p></div>
              }
              @if (documentos.length) {
                <table mat-table [dataSource]="documentos" class="docs-table">
                  <ng-container matColumnDef="documentType"><th mat-header-cell *matHeaderCellDef>Tipo</th><td mat-cell *matCellDef="let d">{{ d.documentType }}</td></ng-container>
                  <ng-container matColumnDef="documentNumber"><th mat-header-cell *matHeaderCellDef>Número</th><td mat-cell *matCellDef="let d">{{ d.documentNumber || '-' }}</td></ng-container>
                  <ng-container matColumnDef="status"><th mat-header-cell *matHeaderCellDef>Status</th><td mat-cell *matCellDef="let d">{{ docStatusLabel(d.status) }}</td></ng-container>
                  <ng-container matColumnDef="issueDate"><th mat-header-cell *matHeaderCellDef>Emissão</th><td mat-cell *matCellDef="let d">{{ d.issueDate ? (d.issueDate | date:'dd/MM/yyyy') : '-' }}</td></ng-container>
                  <tr mat-header-row *matHeaderRowDef="docCols"></tr>
                  <tr mat-row *matRowDef="let r; columns: docCols"></tr>
                </table>
              }
            </div>
          </mat-tab>

          <mat-tab [label]="'Divergências' + (divergencias.length ? ' (' + divergencias.length + ')' : '')">
            <div class="tab-content">
              @if (!loadingTabs && divergencias.length === 0) {
                <div class="empty-state">
                  <mat-icon>rule</mat-icon>
                  <p>{{ re.status === 'IMPORTADO' || re.status === 'PENDENTE' ? 'Este RE ainda não foi validado.' : 'Nenhuma divergência encontrada.' }}</p>
                  <button mat-stroked-button color="primary" (click)="validar()" [disabled]="busy || !canEdit">Validar agora</button>
                </div>
              }
              @if (divergencias.length) {
                <table mat-table [dataSource]="divergencias" class="divergence-table">
                  <ng-container matColumnDef="field"><th mat-header-cell *matHeaderCellDef>Campo</th><td mat-cell *matCellDef="let d">{{ d.field }}</td></ng-container>
                  <ng-container matColumnDef="reValue"><th mat-header-cell *matHeaderCellDef>Valor no RE</th><td mat-cell *matCellDef="let d"><span class="re-value">{{ d.reValue || '-' }}</span></td></ng-container>
                  <ng-container matColumnDef="currentValue"><th mat-header-cell *matHeaderCellDef>Cadastro atual</th><td mat-cell *matCellDef="let d"><span class="current-value">{{ d.currentValue || '-' }}</span></td></ng-container>
                  <ng-container matColumnDef="severity"><th mat-header-cell *matHeaderCellDef>Severidade</th><td mat-cell *matCellDef="let d">{{ severityLabel(d.severity) }}</td></ng-container>
                  <ng-container matColumnDef="suggestion"><th mat-header-cell *matHeaderCellDef>Sugestão</th>
                    <td mat-cell *matCellDef="let d"><div class="suggestion-cell">{{ d.suggestion || '-' }}<span class="confidence-badge">{{ d.aiConfidence }}%</span></div></td></ng-container>
                  <tr mat-header-row *matHeaderRowDef="divCols"></tr>
                  <tr mat-row *matRowDef="let r; columns: divCols" [ngClass]="'divergence-row-' + severityColor(r.severity)"></tr>
                </table>
              }
            </div>
          </mat-tab>

          <mat-tab label="Timeline">
            <div class="tab-content">
              @if (!loadingTabs && timeline.length === 0) {
                <div class="empty-state"><mat-icon>history</mat-icon><p>Sem eventos registrados</p></div>
              }
              <div class="timeline-container">
                @for (ev of timeline; track ev.id) {
                  <div class="timeline-event event-blue">
                    <div class="timeline-marker"><mat-icon>event</mat-icon></div>
                    <div class="timeline-event-header">
                      <h4>{{ ev.event }}</h4>
                      <span class="timeline-date">{{ ev.date | date:'dd/MM/yyyy HH:mm' }}</span>
                    </div>
                    @if (ev.details) { <p class="timeline-description">{{ ev.details }}</p> }
                    <div class="timeline-meta"><span class="meta-item"><mat-icon>person</mat-icon>{{ ev.user }}</span></div>
                  </div>
                }
              </div>
            </div>
          </mat-tab>

          <mat-tab label="IA & Insights">
            <div class="tab-content">
              @if (insightsLoading) { <mat-progress-bar mode="indeterminate"></mat-progress-bar> }
              @if (insightsError) { <p class="error-text" role="alert">{{ insightsError }}</p> }
              @if (!insights && !insightsLoading) {
                <div class="empty-state">
                  <mat-icon>auto_awesome</mat-icon>
                  <p>Nenhuma análise gerada para este RE.</p>
                  <p class="credit-note">A geração de análise com IA consome créditos de IA da sua organização.</p>
                  <button mat-raised-button color="primary" (click)="gerarInsights()">
                    <mat-icon>auto_awesome</mat-icon> Gerar análise com IA
                  </button>
                </div>
              }
              @if (insights; as ins) {
                <div class="insights-section">
                  <div class="risk-badge-section">
                    <span class="risk-label">Prontidão para conversão:</span>
                    <span class="risk-badge" [ngClass]="'risk-' + readinessColor(ins.conversionReadiness)">{{ readinessLabel(ins.conversionReadiness) }}</span>
                  </div>
                  <div class="insights-scores">
                    <div class="score-card">
                      <h4>Score de migração</h4>
                      <div class="score-gauge"><div class="gauge-fill" [ngClass]="'gauge-' + scoreColor(ins.migrationScore)" [style.width.%]="ins.migrationScore"></div></div>
                      <span class="gauge-value">{{ ins.migrationScore }}%</span>
                    </div>
                    <div class="score-card">
                      <h4>Score de consistência</h4>
                      <div class="score-gauge"><div class="gauge-fill" [ngClass]="'gauge-' + scoreColor(ins.consistencyScore)" [style.width.%]="ins.consistencyScore"></div></div>
                      <span class="gauge-value">{{ ins.consistencyScore }}%</span>
                    </div>
                  </div>
                  @if (ins.executiveSummary) {
                    <div class="executive-summary"><h4><mat-icon>summarize</mat-icon> Resumo executivo</h4><p>{{ ins.executiveSummary }}</p></div>
                  }
                  @if (ins.suggestions.length) {
                    <div class="suggestions-section">
                      <h4><mat-icon>lightbulb</mat-icon> Sugestões</h4>
                      @for (s of ins.suggestions; track $index) {
                        <div class="suggestion-item">
                          <div class="suggestion-header"><strong>{{ s.field }}</strong><span class="confidence-badge">{{ s.confidence }}%</span></div>
                          <p class="suggestion-text">{{ s.suggestion }}</p>
                          <p class="suggestion-reason">{{ s.reason }}</p>
                          <span class="suggestion-source">Fonte: {{ s.source }}</span>
                        </div>
                      }
                    </div>
                  }
                  <div class="insights-meta">
                    <span>{{ ins.cached ? 'Resultado em cache' : 'Análise nova' }} · Modelo {{ ins.model }} · {{ ins.generatedAt | date:'dd/MM/yyyy HH:mm' }}</span>
                    <button mat-stroked-button color="primary" (click)="gerarInsights()" [disabled]="insightsLoading"
                            matTooltip="Consome créditos de IA">
                      <mat-icon>refresh</mat-icon> Reanalisar
                    </button>
                  </div>
                </div>
              }
            </div>
          </mat-tab>
        </mat-tab-group>
      </mat-dialog-content>
    </div>
  `,
  styleUrls: ['./re-detail-dialog.component.scss']
})
export class ReDetailDialogComponent implements OnInit, OnDestroy {
  private readonly svc = inject(RE_SERVICE);
  private readonly refs = inject(REFERENCIAS_SERVICE);
  private readonly fb = inject(FormBuilder);
  private readonly dialogRef = inject(MatDialogRef<ReDetailDialogComponent, string | undefined>);
  private readonly snack = inject(MatSnackBar);
  private readonly data = inject<ReDetailDialogData>(MAT_DIALOG_DATA);
  private readonly destroy$ = new Subject<void>();

  re: RegistroExportacao = this.data.re;
  changed = false;
  busy = false;
  editing = false;
  saving = false;
  saveError = '';
  conflict = false;

  loadingTabs = true;
  tabError = '';
  itens: REProduct[] = [];
  documentos: REDocument[] = [];
  divergencias: REDivergence[] = [];
  timeline: RETimelineEvent[] = [];

  insights: REAIInsights | null = null;
  insightsLoading = false;
  insightsError = '';

  loadingRefs = true;
  paises: RefOption[] = [];
  portos: RefOption[] = [];
  clientes: RefOption[] = [];
  incoterms: RefOption[] = [];
  modais: RefOption[] = [];
  moedas: RefOption[] = [];

  productCols = ['productName', 'ncm', 'quantity', 'value', 'netWeightKg', 'grossWeightKg', 'lot'];
  docCols = ['documentType', 'documentNumber', 'status', 'issueDate'];
  divCols = ['field', 'reValue', 'currentValue', 'severity', 'suggestion'];

  form: FormGroup = this.fb.group({
    reNumber: [''],
    originalDate: [''],
    operationNature: [''],
    exporterName: ['', Validators.required],
    exporterCnpj: ['', [Validators.required, cnpjValidator()]],
    clientName: ['', Validators.required],
    destinationCountry: ['', Validators.required],
    portOrigin: ['', Validators.required],
    incoterm: ['', Validators.required],
    transportMode: ['', Validators.required],
    currency: ['', Validators.required],
    totalValue: [null as number | null, [Validators.required, Validators.min(0.01)]],
  });

  statusColor = reStatusColor;
  statusIcon = reStatusIcon;
  scoreColor = reScoreColor;

  get canEdit(): boolean { return this.re.status !== 'CONVERTIDO' && this.re.status !== 'ARQUIVADO'; }
  get canConvert(): boolean { return this.re.status === 'VALIDADO' && !this.re.linkedDueId; }

  ngOnInit(): void {
    this.loadTabs();
    this.loadInsights();
    const load = <T>(obs: import('rxjs').Observable<T>, apply: (v: T) => void) =>
      obs.pipe(takeUntil(this.destroy$)).subscribe({
        next: apply,
        error: (err) => this.snack.open(apiErrorMessage(err, 'Erro ao carregar cadastros de referência'), 'Fechar', { duration: 5000 })
      });
    load(this.refs.paises(), (v) => (this.paises = v));
    load(this.refs.portos('ORIGEM'), (v) => (this.portos = v));
    load(this.refs.importadores(), (v) => (this.clientes = v));
    load(this.refs.incoterms(), (v) => (this.incoterms = v));
    load(this.refs.modais(), (v) => (this.modais = v));
    load(this.refs.moedas(), (v) => { this.moedas = v; this.loadingRefs = false; });
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  close(): void {
    this.dialogRef.close(this.changed ? 'refresh' : undefined);
  }

  // ---------- Leitura ----------

  readFields(): { label: string; value: string }[] {
    const r = this.re;
    const lbl = (list: RefOption[], v: string) => {
      const o = list.find((x) => x.value === v);
      return o ? refLabel(o) : v;
    };
    return [
      { label: 'Número do RE', value: r.reNumber },
      { label: 'Exportador', value: r.exporterName },
      { label: 'CNPJ', value: r.exporterCnpj },
      { label: 'Cliente', value: lbl(this.clientes, r.clientName) },
      { label: 'País destino', value: lbl(this.paises, r.destinationCountry) },
      { label: 'Porto de origem', value: lbl(this.portos, r.portOrigin) },
      { label: 'Incoterm', value: lbl(this.incoterms, r.incoterm) },
      { label: 'Modal', value: lbl(this.modais, r.transportMode) },
      { label: 'Natureza da operação', value: r.operationNature },
      { label: 'Moeda', value: r.currency },
      { label: 'Valor total', value: r.totalValue != null ? r.totalValue.toLocaleString('pt-BR', { minimumFractionDigits: 2 }) : '' },
      { label: 'Origem dos dados', value: this.sourceLabel(r.originalSource) },
      { label: 'Data original', value: r.originalDate ? new Date(r.originalDate).toLocaleDateString('pt-BR') : '' },
      { label: 'Score de migração', value: r.migrationScore != null ? r.migrationScore + '%' : '' },
      { label: 'Score de consistência', value: r.consistencyScore != null ? r.consistencyScore + '%' : '' },
      { label: 'DU-E vinculada', value: r.linkedDueNumber ?? '' },
    ];
  }

  private sourceLabel(s: string): string {
    return s === 'ARQUIVO_ERP' ? 'Arquivo do ERP' : s === 'DOCUMENTO_OCR' ? 'Documento (OCR)' : s === 'MANUAL' ? 'Cadastro manual' : s;
  }

  docStatusLabel(s: string): string {
    return ({ VALID: 'Válido', EXPIRED: 'Vencido', PENDING: 'Pendente', CONVERTED: 'Convertido' } as Record<string, string>)[s] ?? s;
  }

  severityLabel(s: string): string {
    return ({ HIGH: 'Alta', MEDIUM: 'Média', LOW: 'Baixa' } as Record<string, string>)[s] ?? s;
  }

  severityColor(s: string): string { return s === 'HIGH' ? 'red' : s === 'MEDIUM' ? 'orange' : 'green'; }

  readinessLabel(r: string): string {
    return ({ READY: 'Pronto', NEEDS_REVIEW: 'Requer revisão', NOT_READY: 'Não pronto' } as Record<string, string>)[r] ?? r;
  }

  readinessColor(r: string): string { return r === 'READY' ? 'green' : r === 'NEEDS_REVIEW' ? 'orange' : 'red'; }

  private loadTabs(): void {
    this.loadingTabs = true;
    this.tabError = '';
    let pending = 4;
    const done = () => { if (--pending === 0) this.loadingTabs = false; };
    const fail = (err: unknown) => { this.tabError = apiErrorMessage(err, 'Erro ao carregar dados do RE'); done(); };
    const id = this.re.id;
    this.svc.itens(id).pipe(takeUntil(this.destroy$)).subscribe({ next: (v) => { this.itens = v ?? []; done(); }, error: fail });
    this.svc.documentos(id).pipe(takeUntil(this.destroy$)).subscribe({ next: (v) => { this.documentos = v ?? []; done(); }, error: fail });
    this.svc.divergencias(id).pipe(takeUntil(this.destroy$)).subscribe({ next: (v) => { this.divergencias = v ?? []; done(); }, error: fail });
    this.svc.timeline(id).pipe(takeUntil(this.destroy$)).subscribe({ next: (v) => { this.timeline = v ?? []; done(); }, error: fail });
  }

  reload(): void {
    this.svc.obter(this.re.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (r) => {
        this.re = r;
        this.conflict = false;
        this.saveError = '';
        this.editing = false;
        this.changed = true;
        this.loadTabs();
      },
      error: (err) => (this.saveError = apiErrorMessage(err, 'Erro ao recarregar o RE'))
    });
  }

  private applyUpdated(r: RegistroExportacao): void {
    this.re = r;
    this.changed = true;
    this.loadTabs();
  }

  // ---------- Edição ----------

  startEdit(): void {
    const r = this.re;
    this.form.reset({
      reNumber: r.reNumber, originalDate: r.originalDate ? r.originalDate.substring(0, 10) : '',
      operationNature: r.operationNature ?? '', exporterName: r.exporterName, exporterCnpj: r.exporterCnpj,
      clientName: r.clientName, destinationCountry: r.destinationCountry, portOrigin: r.portOrigin,
      incoterm: r.incoterm, transportMode: r.transportMode, currency: r.currency, totalValue: r.totalValue
    });
    this.saveError = '';
    this.conflict = false;
    this.editing = true;
  }

  cancelEdit(): void { this.editing = false; this.saveError = ''; }

  save(): void {
    this.saveError = '';
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      this.saveError = 'Preencha os campos obrigatórios destacados.';
      return;
    }
    const v = this.form.getRawValue();
    const body: REWriteRequest = {
      reNumber: v.reNumber?.trim() || undefined,
      originalDate: v.originalDate || null,
      operationNature: v.operationNature?.trim() || undefined,
      exporterName: v.exporterName.trim(),
      exporterCnpj: v.exporterCnpj,
      clientName: v.clientName,
      destinationCountry: v.destinationCountry,
      portOrigin: v.portOrigin,
      incoterm: v.incoterm,
      transportMode: v.transportMode,
      currency: v.currency,
      totalValue: Number(v.totalValue),
      version: this.re.version
    };
    this.saving = true;
    this.svc.atualizar(this.re.id, body).pipe(takeUntil(this.destroy$)).subscribe({
      next: (r) => {
        this.saving = false;
        this.editing = false;
        this.snack.open('RE atualizado', 'Fechar', { duration: 3000 });
        this.applyUpdated(r);
      },
      error: (err) => {
        this.saving = false;
        if (err?.status === 409) this.conflict = true;
        else this.saveError = apiErrorMessage(err, 'Erro ao salvar o RE');
      }
    });
  }

  // ---------- Ações ----------

  validar(): void {
    this.busy = true;
    this.svc.validar(this.re.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (r) => {
        this.busy = false;
        this.snack.open(`RE ${r.reNumber}: ${r.statusLabel || r.status}`, 'Fechar', { duration: 4000 });
        this.applyUpdated(r);
      },
      error: (err) => { this.busy = false; this.snack.open(apiErrorMessage(err, 'Erro ao validar o RE'), 'Fechar', { duration: 5000 }); }
    });
  }

  converter(): void {
    this.busy = true;
    this.svc.converter(this.re.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (res) => {
        this.busy = false;
        this.changed = true;
        this.re = res.re;
        this.snack.open(`DU-E ${res.dueNumber} criada como rascunho`, 'Fechar', { duration: 5000 });
        this.close();
      },
      error: (err) => { this.busy = false; this.snack.open(apiErrorMessage(err, 'Erro ao converter para DU-E'), 'Fechar', { duration: 5000 }); }
    });
  }

  // ---------- IA ----------

  private loadInsights(): void {
    this.insightsLoading = true;
    this.insightsError = '';
    this.svc.insights(this.re.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (i) => { this.insights = i; this.insightsLoading = false; },
      error: (err) => {
        this.insightsLoading = false;
        if (err?.status !== 404) this.insightsError = apiErrorMessage(err, 'Erro ao carregar a análise de IA');
      }
    });
  }

  gerarInsights(): void {
    this.insightsLoading = true;
    this.insightsError = '';
    this.svc.gerarInsights(this.re.id).pipe(takeUntil(this.destroy$)).subscribe({
      next: (i) => { this.insights = i; this.insightsLoading = false; },
      error: (err) => {
        this.insightsLoading = false;
        this.insightsError = apiErrorMessage(err, 'Erro ao gerar a análise de IA');
      }
    });
  }
}
