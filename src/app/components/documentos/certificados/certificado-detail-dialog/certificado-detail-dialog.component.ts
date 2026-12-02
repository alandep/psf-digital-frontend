import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatMenuModule } from '@angular/material/menu';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';

import { CERTIFICADOS_SERVICE } from '../../../../services/certificados/certificados-service.token';
import { apiErrorMessage } from '../../../../services/finance/finance-utils';
import {
  CertificadoAIInsights, CertificadoDocumento, CertificadoExportacao, CertificadoOcr, CertificadoOption,
  CertificadoOptions, CertificadoRequirement, CertificadoStatus, CertificadoTimelineEvent, CertificadoValidation,
  podeRenovar
} from '../../../../../types/certificados-exportacao';
import {
  fmtDate, fmtDateTime, levelColor, levelLabel, riskColor, riskLabel, saveBlob, scoreColor, severityColor,
  statusColor, statusIcon, tipoColor
} from '../certificados-utils';
import { CertificadoFormDialogComponent, CertificadoFormDialogData } from '../certificado-form-dialog/certificado-form-dialog.component';

export interface CertificadoDetailDialogData {
  certificado: CertificadoExportacao;
  options: CertificadoOptions | null;
}

const PROXIMOS: Record<CertificadoStatus, CertificadoStatus[]> = {
  SOLICITADO: ['PENDENTE'],
  PENDENTE: ['EMITIDO'],
  EMITIDO: ['VALIDO'],
  VALIDO: ['VINCULADO'],
  VINCULADO: [],
  VENCIDO: [],
  ARQUIVADO: []
};

const MAX_BYTES = 15 * 1024 * 1024;
const MIMES = ['application/pdf', 'image/png', 'image/jpeg'];

@Component({
  selector: 'app-certificado-detail-dialog',
  standalone: true,
  imports: [
    CommonModule, FormsModule, MatDialogModule, MatButtonModule, MatIconModule, MatTableModule, MatTabsModule,
    MatTooltipModule, MatMenuModule, MatCheckboxModule, MatFormFieldModule, MatInputModule, MatSelectModule,
    MatProgressBarModule, MatSnackBarModule
  ],
  template: `
    <div class="certificado-detail-dialog">
      <div class="dialog-hero">
        <div class="hero-title">
          <mat-icon class="hero-icon">verified</mat-icon>
          <div class="hero-text">
            <h2>{{ cert.certificateNumber }}</h2>
            <div class="hero-chips">
              <span class="tipo-chip" [ngClass]="'tipo-' + tipoColor(cert.tipo)">{{ tipoLabel(cert.tipo) }}</span>
              <span class="status-chip" [ngClass]="'status-' + statusColor(cert.status)">
                <mat-icon class="chip-icon">{{ statusIcon(cert.status) }}</mat-icon>
                {{ statusLabel(cert.status) }}
              </span>
            </div>
          </div>
        </div>
        <div class="hero-actions">
          <button mat-raised-button color="primary" (click)="validar()" [disabled]="busy" matTooltip="Recalcular validações">
            <mat-icon>fact_check</mat-icon> Validar
          </button>
          <button mat-raised-button class="hero-secondary-btn" [matMenuTriggerFor]="statusMenu"
                  [disabled]="busy || proximosStatus.length === 0" matTooltip="Mudar status">
            <mat-icon>swap_horiz</mat-icon> Status
          </button>
          <mat-menu #statusMenu="matMenu">
            <button mat-menu-item *ngFor="let s of proximosStatus" (click)="mudarStatus(s)">
              {{ statusLabel(s) }}
            </button>
          </mat-menu>
          <button mat-raised-button class="hero-secondary-btn" (click)="renovar()" *ngIf="renovavel"
                  [disabled]="busy" matTooltip="Criar novo certificado a partir deste">
            <mat-icon>refresh</mat-icon> Renovar
          </button>
          <button mat-icon-button (click)="baixarPdf()" matTooltip="PDF do certificado" class="hero-btn">
            <mat-icon>picture_as_pdf</mat-icon>
          </button>
          <button mat-icon-button (click)="fechar()" matTooltip="Fechar" class="hero-btn">
            <mat-icon>close</mat-icon>
          </button>
        </div>
      </div>
      <mat-progress-bar *ngIf="busy" mode="indeterminate"></mat-progress-bar>

      <mat-dialog-content class="dialog-body">
        <mat-tab-group animationDuration="200ms">

          <mat-tab label="Dados Gerais">
            <div class="tab-content">
              <div class="tab-toolbar">
                <button mat-stroked-button (click)="editar()" [disabled]="busy">
                  <mat-icon>edit</mat-icon> Editar
                </button>
              </div>
              <div class="detail-grid">
                <div class="detail-item"><span class="detail-label">Nº Certificado</span><span class="detail-value">{{ cert.certificateNumber }}</span></div>
                <div class="detail-item"><span class="detail-label">Tipo</span><span class="detail-value">{{ tipoLabel(cert.tipo) }}</span></div>
                <div class="detail-item"><span class="detail-label">Produto</span><span class="detail-value">{{ cert.productName || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">NCM</span><span class="detail-value">{{ cert.ncm || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">País Destino</span><span class="detail-value">{{ cert.destinationCountry || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Exportador</span><span class="detail-value">{{ cert.exporterName || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Importador</span><span class="detail-value">{{ cert.importerName || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Órgão Emissor</span><span class="detail-value">{{ cert.issuingAuthority || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Data Emissão</span><span class="detail-value">{{ fmtDate(cert.issueDate) }}</span></div>
                <div class="detail-item"><span class="detail-label">Validade</span>
                  <span class="detail-value" [class.text-red]="cert.status === 'VENCIDO'">{{ fmtDate(cert.expiryDate) }}</span></div>
                <div class="detail-item"><span class="detail-label">Exportação Vinculada</span><span class="detail-value">{{ cert.linkedExportNumber || cert.exportId || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">DU-E Vinculada</span><span class="detail-value">{{ cert.linkedDueNumber || cert.dueId || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Lote</span><span class="detail-value">{{ cert.lotNumber || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Score Conformidade</span>
                  <span class="detail-value">
                    <span class="score-badge" *ngIf="cert.complianceScore !== null" [ngClass]="'score-' + scoreColor(cert.complianceScore)">{{ cert.complianceScore }}%</span>
                    <span *ngIf="cert.complianceScore === null">Não validado</span>
                  </span></div>
                <div class="detail-item"><span class="detail-label">Risco de Rejeição</span>
                  <span class="detail-value">
                    <span class="risk-badge" *ngIf="cert.rejectionRisk" [ngClass]="'risk-' + riskColor(cert.rejectionRisk)">{{ riskLabel(cert.rejectionRisk) }}</span>
                    <span *ngIf="!cert.rejectionRisk">-</span>
                  </span></div>
                <div class="detail-item" *ngIf="cert.renewedFrom"><span class="detail-label">Renovação de</span><span class="detail-value">{{ cert.renewedFrom }}</span></div>
                <div class="detail-item wide" *ngIf="cert.notes"><span class="detail-label">Observações</span><span class="detail-value">{{ cert.notes }}</span></div>
              </div>
            </div>
          </mat-tab>

          <mat-tab label="Exigências por País">
            <div class="tab-content">
              <div class="requirements-header">
                <h3>Exigências de {{ cert.destinationCountry || 'país não informado' }} para {{ cert.productName || 'produto não informado' }}</h3>
              </div>
              <div class="state-msg" *ngIf="loading.exigencias">Carregando...</div>
              <div class="state-msg error" *ngIf="errors.exigencias">{{ errors.exigencias }}</div>
              <table mat-table [dataSource]="exigencias" class="requirements-table" *ngIf="exigencias.length > 0">
                <ng-container matColumnDef="certificateType">
                  <th mat-header-cell *matHeaderCellDef>Certificado</th>
                  <td mat-cell *matCellDef="let r">{{ tipoLabel(r.certificateType) }}</td>
                </ng-container>
                <ng-container matColumnDef="level">
                  <th mat-header-cell *matHeaderCellDef>Nível</th>
                  <td mat-cell *matCellDef="let r">
                    <span class="requirement-chip" [ngClass]="'req-' + levelColor(r.level)">{{ levelLabel(r.level) }}</span>
                  </td>
                </ng-container>
                <ng-container matColumnDef="atendida">
                  <th mat-header-cell *matHeaderCellDef>Situação</th>
                  <td mat-cell *matCellDef="let r">
                    <span class="requirement-chip" [ngClass]="r.atendida ? 'req-green' : 'req-orange'">
                      {{ r.atendida ? 'Atendida' : 'Pendente' }}
                    </span>
                  </td>
                </ng-container>
                <ng-container matColumnDef="issuingAuthority">
                  <th mat-header-cell *matHeaderCellDef>Órgão Emissor</th>
                  <td mat-cell *matCellDef="let r">{{ r.issuingAuthority || '-' }}</td>
                </ng-container>
                <ng-container matColumnDef="estimatedProcessingDays">
                  <th mat-header-cell *matHeaderCellDef>Prazo Estimado</th>
                  <td mat-cell *matCellDef="let r">{{ r.estimatedProcessingDays != null ? r.estimatedProcessingDays + ' dias' : '-' }}</td>
                </ng-container>
                <ng-container matColumnDef="validityMonths">
                  <th mat-header-cell *matHeaderCellDef>Validade</th>
                  <td mat-cell *matCellDef="let r">{{ r.validityMonths != null ? r.validityMonths + ' meses' : '-' }}</td>
                </ng-container>
                <ng-container matColumnDef="notes">
                  <th mat-header-cell *matHeaderCellDef>Observações / Fonte</th>
                  <td mat-cell *matCellDef="let r">{{ r.notes || r.source || '-' }}</td>
                </ng-container>
                <tr mat-header-row *matHeaderRowDef="requirementColumns"></tr>
                <tr mat-row *matRowDef="let row; columns: requirementColumns;"></tr>
              </table>
              <div class="empty-state" *ngIf="!loading.exigencias && !errors.exigencias && exigencias.length === 0">
                <mat-icon>info</mat-icon>
                <p>Nenhuma exigência cadastrada para esta combinação país/produto.</p>
              </div>
            </div>
          </mat-tab>

          <mat-tab label="Validação">
            <div class="tab-content">
              <div class="state-msg" *ngIf="loading.validacoes">Carregando...</div>
              <div class="state-msg error" *ngIf="errors.validacoes">{{ errors.validacoes }}</div>
              <div class="empty-state" *ngIf="!loading.validacoes && !errors.validacoes && validacoes.length === 0">
                <mat-icon>info</mat-icon>
                <p>Nenhuma validação registrada. Use "Validar" para calcular.</p>
              </div>
              <div class="validations-list">
                <div class="validation-item" *ngFor="let v of validacoes" [ngClass]="'validation-' + validationColor(v.status)">
                  <mat-icon [ngClass]="'text-' + validationColor(v.status)">{{ validationIcon(v.status) }}</mat-icon>
                  <div class="validation-info">
                    <div class="validation-header">
                      <strong>{{ v.checkName }}</strong>
                      <span class="severity-badge" [ngClass]="'severity-' + severityColor(v.severity)">{{ v.severity }}</span>
                    </div>
                    <span class="validation-message">{{ v.message }}</span>
                  </div>
                </div>
              </div>
            </div>
          </mat-tab>

          <mat-tab label="Documentos">
            <div class="tab-content">
              <h4 class="section-title">Arquivo do certificado</h4>
              <div class="state-msg error" *ngIf="errors.documentos">{{ errors.documentos }}</div>
              <div class="file-box">
                <ng-container *ngIf="arquivo as a; else semArquivo">
                  <mat-icon>description</mat-icon>
                  <div class="file-info">
                    <strong>{{ a.fileName || a.documentNumber || 'Arquivo' }}</strong>
                    <span>{{ a.mime }}<ng-container *ngIf="a.sizeBytes"> · {{ (a.sizeBytes / 1024) | number:'1.0-0' }} KB</ng-container></span>
                  </div>
                  <button mat-stroked-button (click)="baixarArquivo()" [disabled]="busy"><mat-icon>download</mat-icon> Baixar</button>
                </ng-container>
                <ng-template #semArquivo><span>Nenhum arquivo anexado.</span></ng-template>
                <input #fileInput type="file" hidden accept=".pdf,.png,.jpg,.jpeg,application/pdf,image/png,image/jpeg"
                       (change)="onFile($event)">
                <button mat-raised-button color="primary" (click)="fileInput.click()" [disabled]="busy">
                  <mat-icon>upload_file</mat-icon> {{ arquivo ? 'Substituir arquivo' : 'Enviar arquivo' }}
                </button>
              </div>
              <div class="hint">PDF, PNG ou JPEG de até 15 MB. O arquivo é lido por OCR para sugerir os dados.</div>

              <div class="ocr-box" *ngIf="ocr">
                <h4 class="section-title">Resultado do OCR</h4>
                <p>
                  Confiança: <strong>{{ ocr.score }}%</strong>
                  <span *ngIf="ocr.needsReview"> · requer revisão</span>
                </p>
                <ul *ngIf="ocr.discrepancies?.length">
                  <li *ngFor="let d of ocr.discrepancies">{{ d }}</li>
                </ul>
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
              <table mat-table [dataSource]="relacionados" class="related-docs-table" *ngIf="relacionados.length > 0">
                <ng-container matColumnDef="documentType">
                  <th mat-header-cell *matHeaderCellDef>Tipo</th>
                  <td mat-cell *matCellDef="let d">{{ d.documentType }}</td>
                </ng-container>
                <ng-container matColumnDef="documentNumber">
                  <th mat-header-cell *matHeaderCellDef>Número</th>
                  <td mat-cell *matCellDef="let d">{{ d.documentNumber }}</td>
                </ng-container>
                <ng-container matColumnDef="entity">
                  <th mat-header-cell *matHeaderCellDef>Entidade</th>
                  <td mat-cell *matCellDef="let d">{{ d.entity || '-' }}</td>
                </ng-container>
                <ng-container matColumnDef="acoes">
                  <th mat-header-cell *matHeaderCellDef></th>
                  <td mat-cell *matCellDef="let d">
                    <button mat-icon-button (click)="removerDocumento(d)" [disabled]="busy" matTooltip="Remover vínculo">
                      <mat-icon>delete</mat-icon>
                    </button>
                  </td>
                </ng-container>
                <tr mat-header-row *matHeaderRowDef="relatedColumns"></tr>
                <tr mat-row *matRowDef="let row; columns: relatedColumns;"></tr>
              </table>
              <p *ngIf="relacionados.length === 0 && !loading.documentos">Nenhum documento relacionado.</p>
              <div class="link-form">
                <mat-form-field appearance="outline">
                  <mat-label>Tipo</mat-label>
                  <mat-select [(ngModel)]="novoDoc.documentType">
                    <mat-option *ngFor="let t of tiposDoc" [value]="t.value">{{ t.label }}</mat-option>
                  </mat-select>
                </mat-form-field>
                <mat-form-field appearance="outline">
                  <mat-label>Número</mat-label>
                  <input matInput [(ngModel)]="novoDoc.documentNumber" maxlength="80">
                </mat-form-field>
                <mat-form-field appearance="outline">
                  <mat-label>Entidade</mat-label>
                  <input matInput [(ngModel)]="novoDoc.entity" maxlength="120">
                </mat-form-field>
                <button mat-stroked-button (click)="vincularDocumento()"
                        [disabled]="busy || !novoDoc.documentType || !novoDoc.documentNumber.trim()">
                  <mat-icon>link</mat-icon> Vincular
                </button>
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
              <div class="timeline-container">
                <div class="timeline-event" *ngFor="let e of timeline; let i = index"
                     [ngClass]="i === timeline.length - 1 ? 'event-blue' : 'event-green'">
                  <div class="timeline-marker">
                    <mat-icon>{{ i === timeline.length - 1 ? 'radio_button_checked' : 'check_circle' }}</mat-icon>
                  </div>
                  <div class="timeline-event-header">
                    <h4>{{ e.event }}</h4>
                    <span class="timeline-date">{{ fmtDateTime(e.date) }}</span>
                  </div>
                  <p class="timeline-description" *ngIf="e.observations">{{ e.observations }}</p>
                  <div class="timeline-meta">
                    <span class="meta-item" *ngIf="e.user"><mat-icon>person</mat-icon> {{ e.user }}</span>
                    <span class="meta-item" *ngIf="e.origin"><mat-icon>integration_instructions</mat-icon> {{ e.origin }}</span>
                  </div>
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
                <p>Ainda não há análise de IA para este certificado.</p>
                <p class="hint">A geração consome créditos de IA da sua empresa.</p>
                <button mat-raised-button color="primary" (click)="gerarInsights()" [disabled]="busy">
                  <mat-icon>auto_awesome</mat-icon> Gerar análise com IA
                </button>
              </div>

              <div class="insights-section" *ngIf="ai as a">
                <div class="insights-meta">
                  <span *ngIf="a.model">Modelo: {{ a.model }}</span>
                  <span *ngIf="a.generatedAt"> · Gerado em {{ fmtDateTime(a.generatedAt) }}</span>
                  <span *ngIf="a.cached"> · resultado em cache</span>
                  <button mat-stroked-button (click)="gerarInsights()" [disabled]="busy" class="reanalisar">
                    <mat-icon>refresh</mat-icon> Reanalisar
                  </button>
                </div>
                <div class="hint">A reanálise consome créditos de IA.</div>
                <div class="insights-scores">
                  <div class="score-card">
                    <h4>Score de Conformidade</h4>
                    <div class="score-gauge">
                      <div class="gauge-fill" [ngClass]="'gauge-' + scoreColor(a.complianceScore)" [style.width.%]="a.complianceScore"></div>
                    </div>
                    <span class="gauge-value">{{ a.complianceScore }}%</span>
                  </div>
                  <div class="score-card">
                    <h4>Risco de Rejeição</h4>
                    <span class="risk-badge risk-large" [ngClass]="'risk-' + riskColor(a.rejectionRisk)">{{ riskLabel(a.rejectionRisk) }}</span>
                  </div>
                </div>

                <div class="alerts-section" *ngIf="a.alerts?.length">
                  <h4><mat-icon>warning</mat-icon> Alertas</h4>
                  <div class="alert-item" *ngFor="let al of a.alerts" [ngClass]="'alert-' + severityColor(al.severity)">
                    <mat-icon>report_problem</mat-icon>
                    <div class="alert-content">
                      <span class="alert-message">{{ al.message }}</span>
                      <span class="severity-badge" [ngClass]="'severity-' + severityColor(al.severity)">{{ al.severity }}</span>
                    </div>
                  </div>
                </div>

                <div class="suggestions-section" *ngIf="a.suggestions?.length">
                  <h4><mat-icon>lightbulb</mat-icon> Recomendações IA</h4>
                  <div class="suggestion-item" *ngFor="let s of a.suggestions">
                    <div class="suggestion-header">
                      <strong>{{ s.action }}</strong>
                      <span class="impact-badge" [ngClass]="'impact-' + (s.impact || '').toLowerCase()">{{ s.impact }}</span>
                    </div>
                    <p class="suggestion-text">{{ s.reason }}</p>
                    <div class="suggestion-meta">
                      <span *ngIf="s.norm"><mat-icon>gavel</mat-icon> {{ s.norm }}</span>
                      <span class="confidence-badge" [ngClass]="'score-' + scoreColor(s.confidence)">{{ s.confidence }}% confiança</span>
                    </div>
                  </div>
                </div>

                <div class="executive-summary" *ngIf="a.executiveSummary">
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
  styleUrls: ['./certificado-detail-dialog.component.scss'],
  styles: [`
    .tab-toolbar { display: flex; justify-content: flex-end; margin-bottom: 8px; }
    .detail-item.wide { grid-column: 1 / -1; }
    .state-msg { padding: 12px 0; color: #616161; }
    .state-msg.error { color: #b71c1c; }
    .section-title { margin: 16px 0 8px; font-size: 14px; font-weight: 600; }
    .file-box { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; padding: 12px; border: 1px dashed #bdbdbd; border-radius: 6px; }
    .file-info { display: flex; flex-direction: column; flex: 1; min-width: 0; }
    .hint { color: #757575; font-size: 12px; margin: 4px 0; }
    .ocr-box { margin: 12px 0; padding: 12px; background: #f5f9ff; border-radius: 6px; }
    .sug-table { width: 100%; border-collapse: collapse; margin: 8px 0; }
    .sug-table th, .sug-table td { text-align: left; padding: 4px 8px; border-bottom: 1px solid #e0e0e0; }
    .link-form { display: flex; gap: 12px; align-items: center; flex-wrap: wrap; margin-top: 12px; }
    .link-form mat-form-field { flex: 1; min-width: 160px; }
    .insights-meta { display: flex; align-items: center; gap: 4px; flex-wrap: wrap; color: #616161; }
    .reanalisar { margin-left: auto; }
    .empty-state { text-align: center; padding: 24px; color: #616161; }
  `]
})
export class CertificadoDetailDialogComponent implements OnInit {
  private readonly svc = inject(CERTIFICADOS_SERVICE);
  private readonly dialog = inject(MatDialog);
  private readonly dialogRef = inject(MatDialogRef<CertificadoDetailDialogComponent, string>);
  private readonly snack = inject(MatSnackBar);
  private readonly data = inject<CertificadoDetailDialogData>(MAT_DIALOG_DATA);

  cert: CertificadoExportacao = this.data.certificado;
  options = this.data.options;
  changed = false;
  busy = false;

  requirementColumns = ['certificateType', 'level', 'atendida', 'issuingAuthority', 'estimatedProcessingDays', 'validityMonths', 'notes'];
  relatedColumns = ['documentType', 'documentNumber', 'entity', 'acoes'];

  exigencias: CertificadoRequirement[] = [];
  validacoes: CertificadoValidation[] = [];
  timeline: CertificadoTimelineEvent[] = [];
  documentos: CertificadoDocumento[] = [];
  ai: CertificadoAIInsights | null = null;
  ocr: CertificadoOcr | null = null;
  selecionadas = new Set<string>();

  loading = { exigencias: false, validacoes: false, timeline: false, documentos: false, insights: false };
  errors = { exigencias: '', validacoes: '', timeline: '', documentos: '', insights: '' };

  tiposDoc: CertificadoOption[] = [
    { value: 'DUE', label: 'DU-E' },
    { value: 'INVOICE', label: 'Invoice' },
    { value: 'PACKING_LIST', label: 'Packing List' },
    { value: 'EXPORTACAO', label: 'Exportação' }
  ];
  novoDoc = { documentType: '', documentNumber: '', entity: '' };

  // Helpers expostos ao template
  fmtDate = fmtDate; fmtDateTime = fmtDateTime; tipoColor = tipoColor; statusColor = statusColor;
  statusIcon = statusIcon; scoreColor = scoreColor; riskColor = riskColor; riskLabel = riskLabel;
  severityColor = severityColor; levelColor = levelColor; levelLabel = levelLabel;

  get renovavel(): boolean { return podeRenovar(this.cert); }
  get proximosStatus(): CertificadoStatus[] {
    const base = PROXIMOS[this.cert.status] ?? [];
    return this.cert.status === 'ARQUIVADO' ? [] : [...base, 'ARQUIVADO'];
  }
  get arquivo(): CertificadoDocumento | null {
    return this.documentos.find((d) => this.isArquivo(d)) ?? null;
  }
  get relacionados(): CertificadoDocumento[] {
    return this.documentos.filter((d) => !this.isArquivo(d));
  }

  private isArquivo(d: CertificadoDocumento): boolean {
    return (d.kind ?? '').toUpperCase().startsWith('ARQUIVO') || (!!d.mime && !d.documentNumber);
  }

  ngOnInit(): void {
    this.carregarAbas();
    this.carregarInsights();
  }

  tipoLabel(t: string): string {
    return this.options?.tipos.find((o) => o.value === t)?.label ?? this.cert.tipoLabel ?? t;
  }
  statusLabel(s: string): string {
    return this.options?.status.find((o) => o.value === s)?.label ?? (s === this.cert.status ? this.cert.statusLabel : undefined) ?? s;
  }
  validationColor(s: string): string { return s === 'pass' ? 'green' : s === 'fail' ? 'red' : 'orange'; }
  validationIcon(s: string): string { return s === 'pass' ? 'check_circle' : s === 'fail' ? 'cancel' : 'warning'; }

  private carregarAbas(): void {
    const id = this.cert.id;
    this.carregar('exigencias', this.svc.exigencias(id), (r) => (this.exigencias = r), 'Erro ao carregar exigências.');
    this.carregar('validacoes', this.svc.validacoes(id), (r) => (this.validacoes = r), 'Erro ao carregar validações.');
    this.carregar('timeline', this.svc.timeline(id), (r) => (this.timeline = r), 'Erro ao carregar a timeline.');
    this.carregar('documentos', this.svc.documentos(id), (r) => {
      this.documentos = r;
      if (!this.ocr && this.arquivo?.ocrSummary) this.ocr = this.arquivo.ocrSummary;
    }, 'Erro ao carregar documentos.');
  }

  private carregar<T>(key: keyof CertificadoDetailDialogComponent['loading'], obs: import('rxjs').Observable<T>,
                      set: (r: T) => void, msg: string): void {
    this.loading[key] = true;
    this.errors[key] = '';
    obs.subscribe({
      next: (r) => { set(r); this.loading[key] = false; },
      error: (err) => { this.errors[key] = apiErrorMessage(err, msg); this.loading[key] = false; }
    });
  }

  private carregarInsights(): void {
    this.loading.insights = true;
    this.errors.insights = '';
    this.svc.insights(this.cert.id).subscribe({
      next: (r) => { this.ai = r; this.loading.insights = false; },
      error: (err: HttpErrorResponse) => {
        this.loading.insights = false;
        if (err?.status === 404) this.ai = null;
        else this.errors.insights = apiErrorMessage(err, 'Erro ao carregar a análise de IA.');
      }
    });
  }

  private atualizarCert(c: CertificadoExportacao): void {
    this.cert = c;
    this.changed = true;
    this.carregarAbas();
  }

  private run<T>(obs: import('rxjs').Observable<T>, ok: (r: T) => void, msg: string): void {
    this.busy = true;
    obs.subscribe({
      next: (r) => { this.busy = false; ok(r); },
      error: (err) => { this.busy = false; this.snack.open(apiErrorMessage(err, msg), 'Fechar', { duration: 5000 }); }
    });
  }

  validar(): void {
    this.run(this.svc.validar(this.cert.id), (c) => {
      this.atualizarCert(c);
      this.snack.open('Certificado validado.', 'Fechar', { duration: 3000 });
    }, 'Erro ao validar o certificado.');
  }

  mudarStatus(status: CertificadoStatus): void {
    this.run(this.svc.mudarStatus(this.cert.id, { status }), (c) => {
      this.atualizarCert(c);
      this.snack.open(`Status alterado para ${this.statusLabel(c.status)}.`, 'Fechar', { duration: 3000 });
    }, 'Erro ao alterar o status.');
  }

  renovar(): void {
    this.run(this.svc.renovar(this.cert.id), (c) => {
      this.snack.open(`Certificado ${c.certificateNumber} criado (renovação). Defina a nova validade.`, 'Fechar', { duration: 5000 });
      this.dialogRef.close('refresh');
    }, 'Erro ao renovar o certificado.');
  }

  baixarPdf(): void {
    this.run(this.svc.pdf(this.cert.id), (d) => saveBlob(d), 'Erro ao gerar o PDF.');
  }

  editar(): void {
    const ref = this.dialog.open(CertificadoFormDialogComponent, {
      width: '1000px', maxWidth: '95vw', maxHeight: '92vh', autoFocus: false,
      data: { certificado: this.cert, options: this.options } as CertificadoFormDialogData
    });
    ref.afterClosed().subscribe((c: CertificadoExportacao | undefined) => {
      if (c) {
        this.atualizarCert(c);
        this.snack.open('Certificado atualizado.', 'Fechar', { duration: 3000 });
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
    this.run(this.svc.enviarArquivo(this.cert.id, file), (r) => {
      this.ocr = r.ocr;
      this.selecionadas = new Set((r.ocr?.sugestoes ?? []).map((s) => s.campo));
      this.changed = true;
      this.carregar('documentos', this.svc.documentos(this.cert.id), (d) => (this.documentos = d), 'Erro ao carregar documentos.');
      this.snack.open('Arquivo enviado.', 'Fechar', { duration: 3000 });
    }, 'Erro ao enviar o arquivo.');
  }

  toggleSugestao(campo: string, on: boolean): void {
    if (on) this.selecionadas.add(campo); else this.selecionadas.delete(campo);
  }

  aplicarSugestoes(): void {
    this.run(this.svc.aplicarSugestoes(this.cert.id, [...this.selecionadas]), (c) => {
      this.ocr = null;
      this.selecionadas.clear();
      this.atualizarCert(c);
      this.snack.open('Sugestões aplicadas.', 'Fechar', { duration: 3000 });
    }, 'Erro ao aplicar as sugestões.');
  }

  baixarArquivo(): void {
    this.run(this.svc.baixarArquivo(this.cert.id), (d) => saveBlob(d), 'Erro ao baixar o arquivo.');
  }

  vincularDocumento(): void {
    const body = {
      documentType: this.novoDoc.documentType,
      documentNumber: this.novoDoc.documentNumber.trim(),
      entity: this.novoDoc.entity.trim() || null
    };
    this.run(this.svc.vincularDocumento(this.cert.id, body), () => {
      this.novoDoc = { documentType: '', documentNumber: '', entity: '' };
      this.changed = true;
      this.carregar('documentos', this.svc.documentos(this.cert.id), (d) => (this.documentos = d), 'Erro ao carregar documentos.');
    }, 'Erro ao vincular o documento.');
  }

  removerDocumento(d: CertificadoDocumento): void {
    this.run(this.svc.removerDocumento(this.cert.id, d.id), () => {
      this.documentos = this.documentos.filter((x) => x.id !== d.id);
      this.changed = true;
    }, 'Erro ao remover o documento.');
  }

  // --- IA ---
  gerarInsights(): void {
    this.run(this.svc.gerarInsights(this.cert.id), (r) => {
      this.ai = r;
      this.errors.insights = '';
    }, 'Erro ao gerar a análise de IA.');
  }

  fechar(): void {
    this.dialogRef.close(this.changed ? 'refresh' : undefined);
  }
}
