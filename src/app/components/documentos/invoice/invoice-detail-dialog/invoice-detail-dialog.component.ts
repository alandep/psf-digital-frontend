import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { Observable } from 'rxjs';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatDividerModule } from '@angular/material/divider';
import { MatMenuModule } from '@angular/material/menu';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';

import { INVOICES_SERVICE } from '../../../../services/invoices/invoices-service.token';
import { apiErrorMessage } from '../../../../services/finance/finance-utils';
import {
  Invoice, InvoiceAIInsights, InvoiceOcr, InvoiceOptions, InvoiceProduct, InvoiceRelatedDoc, InvoiceStatus,
  InvoiceTimelineEvent, InvoiceValidation
} from '../../../../../types/invoice';
import {
  PROXIMOS_STATUS, fmtDate, fmtDateTime, fmtMoney, podeEditar, saveBlob, scoreColor, severityColor, statusColor, statusIcon
} from '../invoice-utils';
import { InvoiceFormDialogComponent, InvoiceFormDialogData } from '../invoice-form-dialog/invoice-form-dialog.component';

export interface InvoiceDetailDialogData {
  invoice: Invoice;
  options: InvoiceOptions | null;
}

const MAX_BYTES = 15 * 1024 * 1024;
const MIMES = ['application/pdf', 'image/png', 'image/jpeg'];

@Component({
  selector: 'app-invoice-detail-dialog',
  standalone: true,
  imports: [
    CommonModule, FormsModule, MatDialogModule, MatButtonModule, MatIconModule, MatTableModule, MatTabsModule,
    MatTooltipModule, MatDividerModule, MatMenuModule, MatCheckboxModule, MatFormFieldModule, MatInputModule,
    MatSelectModule, MatProgressBarModule, MatSnackBarModule
  ],
  template: `
    <div class="invoice-detail-dialog">
      <div class="dialog-hero">
        <div class="hero-title">
          <mat-icon class="hero-icon">receipt</mat-icon>
          <div class="hero-text">
            <h2>{{ invoice.invoiceNumber }}</h2>
            <div class="hero-badges">
              <span class="status-chip" [ngClass]="'status-' + statusColor(invoice.status)">
                <mat-icon class="chip-icon">{{ statusIcon(invoice.status) }}</mat-icon>
                {{ statusLabel(invoice.status) }}
              </span>
              <span class="currency-badge currency-large" [ngClass]="'currency-' + (invoice.currency || '').toLowerCase()">
                {{ fmtMoney(invoice.totalValue, invoice.currency) }}
              </span>
            </div>
          </div>
        </div>
        <div class="hero-actions">
          <button mat-raised-button color="primary" (click)="validar()" [disabled]="busy || !editavel" matTooltip="Recalcular validações">
            <mat-icon>fact_check</mat-icon> Validar
          </button>
          <button mat-raised-button class="hero-raised-btn" [matMenuTriggerFor]="statusMenu"
                  [disabled]="busy || proximosStatus.length === 0" matTooltip="Mudar status">
            <mat-icon>{{ invoice.status === 'VALIDADA' ? 'check_circle' : invoice.status === 'APROVADA' ? 'send' : 'swap_horiz' }}</mat-icon>
            {{ invoice.status === 'VALIDADA' ? 'Aprovar' : invoice.status === 'APROVADA' ? 'Enviar' : 'Status' }}
          </button>
          <mat-menu #statusMenu="matMenu">
            <button mat-menu-item *ngFor="let s of proximosStatus" (click)="mudarStatus(s)">
              {{ statusLabel(s) }}
            </button>
          </mat-menu>
          <button mat-raised-button (click)="baixar('pdf')" matTooltip="Gerar PDF" class="hero-raised-btn" [disabled]="busy">
            <mat-icon>picture_as_pdf</mat-icon> PDF
          </button>
          <button mat-raised-button (click)="baixar('docx')" matTooltip="Gerar DOCX" class="hero-raised-btn" [disabled]="busy">
            <mat-icon>article</mat-icon> DOCX
          </button>
          <button mat-icon-button (click)="fechar()" matTooltip="Fechar" class="hero-btn">
            <mat-icon>close</mat-icon>
          </button>
        </div>
      </div>
      <mat-progress-bar *ngIf="busy" mode="indeterminate"></mat-progress-bar>

      <mat-dialog-content class="dialog-body">
        <mat-tab-group>
          <mat-tab label="Dados Gerais">
            <div class="tab-content">
              <div class="tab-toolbar">
                <button mat-stroked-button (click)="editar()" [disabled]="busy || !editavel"
                        [matTooltip]="editavel ? '' : 'Invoice não pode mais ser editada'">
                  <mat-icon>edit</mat-icon> Editar
                </button>
              </div>
              <div class="detail-grid">
                <div class="detail-item"><span class="detail-label">Exportador</span><span class="detail-value">{{ invoice.exporterName || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">CNPJ</span><span class="detail-value">{{ invoice.exporterCnpj || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Comprador</span><span class="detail-value">{{ invoice.buyerName || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Endereço Comprador</span><span class="detail-value">{{ invoice.buyerAddress || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">País Destino</span><span class="detail-value">{{ invoice.buyerCountry || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Porto Origem</span><span class="detail-value">{{ invoice.portOrigin || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Porto Destino</span><span class="detail-value">{{ invoice.portDestination || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Incoterm</span><span class="detail-value">{{ invoice.incoterm || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Forma de Pagamento</span><span class="detail-value">{{ invoice.paymentMethodLabel || invoice.paymentMethod || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Condição de Venda</span><span class="detail-value">{{ invoice.saleConditionLabel || invoice.saleCondition || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Moeda</span><span class="detail-value">{{ invoice.currency || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Taxa de Câmbio</span>
                  <span class="detail-value">
                    {{ invoice.exchangeRate ?? '-' }}
                    <ng-container *ngIf="invoice.exchangeRate">
                      ({{ fmtDate(invoice.exchangeRateDate) }}, {{ invoice.exchangeRateSource === 'BCB_PTAX' ? 'BCB PTAX' : 'manual' }})
                    </ng-container>
                  </span></div>
                <div class="detail-item"><span class="detail-label">Data Emissão</span><span class="detail-value">{{ fmtDate(invoice.issueDate) }}</span></div>
                <div class="detail-item"><span class="detail-label">Contrato</span><span class="detail-value">{{ invoice.contractNumber || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Exportação Vinculada</span><span class="detail-value">{{ invoice.linkedExportNumber || invoice.exportId || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">DU-E Vinculada</span><span class="detail-value">{{ invoice.linkedDueNumber || invoice.dueId || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Packing List</span><span class="detail-value">{{ invoice.packingListNumber || '-' }}</span></div>
                <div class="detail-item"><span class="detail-label">Versão</span><span class="detail-value">v{{ invoice.version }}</span></div>
                <div class="detail-item"><span class="detail-label">Criado por</span><span class="detail-value">{{ invoice.createdBy || '-' }}</span></div>
              </div>
            </div>
          </mat-tab>

          <mat-tab label="Produtos">
            <div class="tab-content">
              <div class="state-msg" *ngIf="loading.itens">Carregando...</div>
              <div class="state-msg error" *ngIf="errors.itens">{{ errors.itens }}</div>
              <div class="empty-state" *ngIf="!loading.itens && !errors.itens && itens.length === 0">
                <mat-icon>info</mat-icon><p>Nenhum item cadastrado. Use "Editar" para adicionar.</p>
              </div>
              <div class="table-container" *ngIf="itens.length > 0">
                <table mat-table [dataSource]="itens" class="products-table">
                  <ng-container matColumnDef="productName">
                    <th mat-header-cell *matHeaderCellDef>Produto</th>
                    <td mat-cell *matCellDef="let p">
                      <div class="product-cell">
                        <strong>{{ p.productName || '-' }}</strong>
                        <span class="product-description">{{ p.commercialDescription }}</span>
                      </div>
                    </td>
                  </ng-container>
                  <ng-container matColumnDef="ncm">
                    <th mat-header-cell *matHeaderCellDef>NCM</th>
                    <td mat-cell *matCellDef="let p">{{ p.ncm || '-' }}</td>
                  </ng-container>
                  <ng-container matColumnDef="quantity">
                    <th mat-header-cell *matHeaderCellDef>Qtd</th>
                    <td mat-cell *matCellDef="let p">{{ p.quantity }} {{ p.unit }}</td>
                  </ng-container>
                  <ng-container matColumnDef="netWeightKg">
                    <th mat-header-cell *matHeaderCellDef>Peso Líq. (kg)</th>
                    <td mat-cell *matCellDef="let p">{{ p.netWeightKg | number:'1.0-3' }}</td>
                  </ng-container>
                  <ng-container matColumnDef="grossWeightKg">
                    <th mat-header-cell *matHeaderCellDef>Peso Bruto (kg)</th>
                    <td mat-cell *matCellDef="let p">{{ p.grossWeightKg | number:'1.0-3' }}</td>
                  </ng-container>
                  <ng-container matColumnDef="unitPrice">
                    <th mat-header-cell *matHeaderCellDef>Preço Unit.</th>
                    <td mat-cell *matCellDef="let p">{{ invoice.currency }} {{ p.unitPrice | number:'1.2-2' }}</td>
                  </ng-container>
                  <ng-container matColumnDef="totalValue">
                    <th mat-header-cell *matHeaderCellDef>Total</th>
                    <td mat-cell *matCellDef="let p"><strong>{{ invoice.currency }} {{ (p.totalValue ?? p.quantity * p.unitPrice) | number:'1.2-2' }}</strong></td>
                  </ng-container>
                  <ng-container matColumnDef="countryOrigin">
                    <th mat-header-cell *matHeaderCellDef>Origem</th>
                    <td mat-cell *matCellDef="let p">{{ p.countryOrigin || '-' }}</td>
                  </ng-container>
                  <tr mat-header-row *matHeaderRowDef="productColumns"></tr>
                  <tr mat-row *matRowDef="let row; columns: productColumns;"></tr>
                </table>
              </div>
            </div>
          </mat-tab>

          <mat-tab label="Totais">
            <div class="tab-content">
              <div class="totals-card">
                <div class="totals-grid">
                  <div class="total-item"><span class="total-label">Subtotal (Produtos)</span><span class="total-value">{{ fmtMoney(invoice.subtotal, invoice.currency) }}</span></div>
                  <div class="total-item"><span class="total-label">Frete</span><span class="total-value positive">+ {{ fmtMoney(invoice.freight, invoice.currency) }}</span></div>
                  <div class="total-item"><span class="total-label">Seguro</span><span class="total-value positive">+ {{ fmtMoney(invoice.insurance, invoice.currency) }}</span></div>
                  <div class="total-item"><span class="total-label">Desconto</span><span class="total-value negative">- {{ fmtMoney(invoice.discount, invoice.currency) }}</span></div>
                  <div class="total-item"><span class="total-label">Outras Despesas</span><span class="total-value positive">+ {{ fmtMoney(invoice.otherExpenses, invoice.currency) }}</span></div>
                  <mat-divider></mat-divider>
                  <div class="total-item total-final">
                    <span class="total-label">VALOR TOTAL{{ invoice.incoterm ? ' (' + invoice.incoterm + ')' : '' }}</span>
                    <span class="total-value final">{{ fmtMoney(invoice.totalValue, invoice.currency) }}</span>
                  </div>
                </div>
                <div class="totals-meta">
                  <div class="meta-card"><mat-icon>scale</mat-icon>
                    <div class="meta-info"><span class="meta-value">{{ invoice.totalNetWeight ?? 0 | number:'1.0-3' }} kg</span><span class="meta-label">Peso Líquido</span></div></div>
                  <div class="meta-card"><mat-icon>scale</mat-icon>
                    <div class="meta-info"><span class="meta-value">{{ invoice.totalGrossWeight ?? 0 | number:'1.0-3' }} kg</span><span class="meta-label">Peso Bruto</span></div></div>
                  <div class="meta-card"><mat-icon>inventory_2</mat-icon>
                    <div class="meta-info"><span class="meta-value">{{ invoice.totalQuantity | number:'1.0-4' }}</span><span class="meta-label">Quantidade Total</span></div></div>
                </div>
              </div>
            </div>
          </mat-tab>

          <mat-tab label="Documentos">
            <div class="tab-content">
              <h4 class="section-title">Arquivo da invoice</h4>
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
              <table mat-table [dataSource]="relacionados" class="related-docs-table" *ngIf="relacionados.length > 0">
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
                <button mat-stroked-button (click)="vincularDocumento()"
                        [disabled]="busy || !novoDoc.documentType || !novoDoc.documentNumber.trim()">
                  <mat-icon>link</mat-icon> Vincular
                </button>
              </div>
            </div>
          </mat-tab>

          <mat-tab label="Validação">
            <div class="tab-content">
              <div class="state-msg" *ngIf="loading.validacoes">Carregando...</div>
              <div class="state-msg error" *ngIf="errors.validacoes">{{ errors.validacoes }}</div>
              <div class="empty-state" *ngIf="!loading.validacoes && !errors.validacoes && validacoes.length === 0">
                <mat-icon>info</mat-icon><p>Nenhuma validação registrada. Use "Validar" para calcular.</p>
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
                    <span class="validation-suggestion" *ngIf="v.suggestion"><mat-icon>lightbulb</mat-icon> {{ v.suggestion }}</span>
                  </div>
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
                <p>Ainda não há análise de IA para esta invoice.</p>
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
                    <h4>Doc Score</h4>
                    <div class="score-gauge">
                      <div class="gauge-fill" [ngClass]="'gauge-' + scoreColor(a.docScore)" [style.width.%]="a.docScore"></div>
                    </div>
                    <span class="gauge-value">{{ a.docScore }}%</span>
                  </div>
                  <div class="score-card">
                    <h4>Probabilidade de Rejeição</h4>
                    <div class="score-gauge">
                      <div class="gauge-fill gauge-rejection"
                           [ngClass]="a.rejectionProbability > 15 ? 'gauge-red' : a.rejectionProbability > 8 ? 'gauge-yellow' : 'gauge-green'"
                           [style.width.%]="a.rejectionProbability"></div>
                    </div>
                    <span class="gauge-value">{{ a.rejectionProbability }}%</span>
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
                  <h4><mat-icon>lightbulb</mat-icon> Sugestões IA (com Explainability)</h4>
                  <div class="suggestion-item" *ngFor="let s of a.suggestions">
                    <div class="suggestion-header">
                      <strong>{{ s.suggestion }}</strong>
                      <span class="impact-badge" [ngClass]="'impact-' + (s.impact || '').toLowerCase()">{{ s.impact }}</span>
                    </div>
                    <p class="suggestion-text">{{ s.reason }}</p>
                    <div class="suggestion-meta">
                      <span *ngIf="s.source"><mat-icon>source</mat-icon> Fonte: {{ s.source }}</span>
                      <span *ngIf="s.field"><mat-icon>tune</mat-icon> Campo: {{ s.field }}</span>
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
  styleUrls: ['./invoice-detail-dialog.component.scss'],
  styles: [`
    .tab-toolbar { display: flex; justify-content: flex-end; margin-bottom: 8px; }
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
export class InvoiceDetailDialogComponent implements OnInit {
  private readonly svc = inject(INVOICES_SERVICE);
  private readonly dialog = inject(MatDialog);
  private readonly dialogRef = inject(MatDialogRef<InvoiceDetailDialogComponent, string>);
  private readonly snack = inject(MatSnackBar);
  private readonly data = inject<InvoiceDetailDialogData>(MAT_DIALOG_DATA);

  invoice: Invoice = this.data.invoice;
  options = this.data.options;
  changed = false;
  busy = false;

  productColumns = ['productName', 'ncm', 'quantity', 'netWeightKg', 'grossWeightKg', 'unitPrice', 'totalValue', 'countryOrigin'];
  relatedColumns = ['documentType', 'documentNumber', 'status', 'acoes'];

  itens: InvoiceProduct[] = [];
  validacoes: InvoiceValidation[] = [];
  timeline: InvoiceTimelineEvent[] = [];
  documentos: InvoiceRelatedDoc[] = [];
  ai: InvoiceAIInsights | null = null;
  ocr: InvoiceOcr | null = null;
  selecionadas = new Set<string>();

  loading = { itens: false, validacoes: false, timeline: false, documentos: false, insights: false };
  errors = { itens: '', validacoes: '', timeline: '', documentos: '', insights: '' };

  tiposDoc = [
    { value: 'DUE', label: 'DU-E' },
    { value: 'PACKING_LIST', label: 'Packing List' },
    { value: 'CERTIFICADO', label: 'Certificado' },
    { value: 'BILL_OF_LADING', label: 'Bill of Lading' },
    { value: 'EXPORTACAO', label: 'Exportação' }
  ];
  novoDoc = { documentType: '', documentNumber: '' };

  fmtDate = fmtDate; fmtDateTime = fmtDateTime; fmtMoney = fmtMoney; statusColor = statusColor;
  statusIcon = statusIcon; scoreColor = scoreColor; severityColor = severityColor;

  get editavel(): boolean { return podeEditar(this.invoice.status); }
  get proximosStatus(): InvoiceStatus[] {
    const base = PROXIMOS_STATUS[this.invoice.status] ?? [];
    return this.invoice.status === 'ARQUIVADA' ? [] : [...base, 'ARQUIVADA'];
  }
  get arquivo(): InvoiceRelatedDoc | null { return this.documentos.find((d) => this.isArquivo(d)) ?? null; }
  get relacionados(): InvoiceRelatedDoc[] { return this.documentos.filter((d) => !this.isArquivo(d)); }

  private isArquivo(d: InvoiceRelatedDoc): boolean {
    return (d.kind ?? '').toUpperCase().startsWith('ARQUIVO') || (!!d.mime && !d.documentNumber);
  }

  ngOnInit(): void {
    this.carregarAbas();
    this.carregarInsights();
  }

  statusLabel(s: string): string {
    return this.options?.status.find((o) => o.value === s)?.label
      ?? (s === this.invoice.status ? this.invoice.statusLabel : undefined) ?? s;
  }
  validationColor(s: string): string { return s === 'pass' ? 'green' : s === 'fail' ? 'red' : 'orange'; }
  validationIcon(s: string): string { return s === 'pass' ? 'check_circle' : s === 'fail' ? 'cancel' : 'warning'; }

  private carregarAbas(): void {
    const id = this.invoice.id;
    this.carregar('itens', this.svc.itens(id), (r) => (this.itens = r), 'Erro ao carregar os itens.');
    this.carregar('validacoes', this.svc.validacoes(id), (r) => (this.validacoes = r), 'Erro ao carregar validações.');
    this.carregar('timeline', this.svc.timeline(id), (r) => (this.timeline = r), 'Erro ao carregar a timeline.');
    this.carregarDocumentos();
  }

  private carregarDocumentos(): void {
    this.carregar('documentos', this.svc.documentos(this.invoice.id), (r) => {
      this.documentos = r;
      if (!this.ocr && this.arquivo?.ocrSummary) this.ocr = this.arquivo.ocrSummary;
    }, 'Erro ao carregar documentos.');
  }

  private carregar<T>(key: keyof InvoiceDetailDialogComponent['loading'], obs: Observable<T>,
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
    this.svc.insights(this.invoice.id).subscribe({
      next: (r) => { this.ai = r; this.loading.insights = false; },
      error: (err: HttpErrorResponse) => {
        this.loading.insights = false;
        if (err?.status === 404) this.ai = null;
        else this.errors.insights = apiErrorMessage(err, 'Erro ao carregar a análise de IA.');
      }
    });
  }

  private atualizar(i: Invoice): void {
    this.invoice = i;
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
    this.run(this.svc.validar(this.invoice.id), (i) => {
      this.atualizar(i);
      this.snack.open('Invoice validada.', 'Fechar', { duration: 3000 });
    }, 'Erro ao validar a invoice.');
  }

  mudarStatus(status: InvoiceStatus): void {
    this.run(this.svc.mudarStatus(this.invoice.id, { status }), (i) => {
      this.atualizar(i);
      this.snack.open(`Status alterado para ${this.statusLabel(i.status)}.`, 'Fechar', { duration: 3000 });
    }, 'Erro ao alterar o status.');
  }

  baixar(tipo: 'pdf' | 'docx'): void {
    const obs = tipo === 'pdf' ? this.svc.pdf(this.invoice.id) : this.svc.docx(this.invoice.id);
    this.run(obs, (d) => saveBlob(d), `Erro ao gerar o ${tipo.toUpperCase()}.`);
  }

  editar(): void {
    this.dialog.open(InvoiceFormDialogComponent, {
      width: '1100px', maxWidth: '95vw', maxHeight: '92vh', autoFocus: false,
      data: { invoice: this.invoice, options: this.options } as InvoiceFormDialogData
    }).afterClosed().subscribe((i: Invoice | undefined) => {
      if (i) {
        this.atualizar(i);
        this.snack.open('Invoice atualizada.', 'Fechar', { duration: 3000 });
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
    this.run(this.svc.enviarArquivo(this.invoice.id, file), (r) => {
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
    this.run(this.svc.aplicarSugestoes(this.invoice.id, [...this.selecionadas]), (i) => {
      this.ocr = null;
      this.selecionadas.clear();
      this.atualizar(i);
      this.snack.open('Sugestões aplicadas.', 'Fechar', { duration: 3000 });
    }, 'Erro ao aplicar as sugestões.');
  }

  baixarArquivo(): void {
    this.run(this.svc.baixarArquivo(this.invoice.id), (d) => saveBlob(d), 'Erro ao baixar o arquivo.');
  }

  vincularDocumento(): void {
    const body = { documentType: this.novoDoc.documentType, documentNumber: this.novoDoc.documentNumber.trim() };
    this.run(this.svc.vincularDocumento(this.invoice.id, body), () => {
      this.novoDoc = { documentType: '', documentNumber: '' };
      this.changed = true;
      this.carregarDocumentos();
    }, 'Erro ao vincular o documento.');
  }

  removerDocumento(d: InvoiceRelatedDoc): void {
    this.run(this.svc.removerDocumento(this.invoice.id, d.id), () => {
      this.documentos = this.documentos.filter((x) => x.id !== d.id);
      this.changed = true;
    }, 'Erro ao remover o documento.');
  }

  // --- IA ---
  gerarInsights(): void {
    this.run(this.svc.gerarInsights(this.invoice.id), (r) => {
      this.ai = r;
      this.errors.insights = '';
    }, 'Erro ao gerar a análise de IA.');
  }

  fechar(): void {
    this.dialogRef.close(this.changed ? 'refresh' : undefined);
  }
}
