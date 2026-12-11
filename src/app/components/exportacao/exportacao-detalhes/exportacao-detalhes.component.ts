import { MatBadgeModule } from '@angular/material/badge';
import { Component, OnInit, Inject, Optional } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { Router, ActivatedRoute } from '@angular/router';
import { EXPORTACAO_SERVICE } from '../../../services/exportacao/exportacao-service.token';
import {
  DocumentoResumo,
  ExportacaoCompleta,
  IExportacaoService
} from '../../../services/exportacao/exportacao-service.interface';
import { Exportacao } from '../../../../types/exportacao';
import { mensagemErro } from '../../../services/http-erro';

// Imports Angular Material
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatDialogModule } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTabsModule } from '@angular/material/tabs';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatListModule } from '@angular/material/list';
import { MatDividerModule } from '@angular/material/divider';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatTableModule } from '@angular/material/table';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { MatMenuModule } from '@angular/material/menu';

@Component({
  selector: 'app-exportacao-detalhes',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    MatDialogModule,
    MatButtonModule,
    MatIconModule,
    MatTabsModule,
    MatCardModule,
    MatChipsModule,
    MatProgressBarModule,
    MatBadgeModule,
    MatListModule,
    MatDividerModule,
    MatTooltipModule,
    MatTableModule,
    MatProgressSpinnerModule,
    MatSnackBarModule,
    MatMenuModule
  ],
  templateUrl: './exportacao-detalhes.component.html',
  styleUrls: ['./exportacao-detalhes.component.scss']
})
export class ExportacaoDetalhesComponent implements OnInit {
  
  exportacao?: ExportacaoCompleta;
  loading = false;
  notFound = false;
  isDialog: boolean = false;
  exportacaoId?: string;
  

  // Dados das abas (derivados do detalhe consolidado do backend)
  trackingData: { status: string; date: string; location?: string | null; description?: string }[] = [];
  documentsData: DocumentoResumo[] = [];
  complianceData: { score: number; description: string; checks: { name: string; description: string; passed: boolean }[] } | null = null;
  aiAnalysis: { resposta: string; origem: string } | null = null;

  documentsColumns = ['document_type', 'status', 'upload_date', 'actions'];

  constructor(
    @Inject(EXPORTACAO_SERVICE) private exportacaoService: IExportacaoService,
    private router: Router,
    private route: ActivatedRoute,
    private snackBar: MatSnackBar,
    @Optional() public dialogRef?: MatDialogRef<ExportacaoDetalhesComponent>,
    @Optional() @Inject(MAT_DIALOG_DATA) public data?: { exportacao: Exportacao }
  ) {
    this.isDialog = !!dialogRef;
    this.exportacaoId = this.isDialog ? this.data?.exportacao?.export_id : this.route.snapshot.params['id'];
  }

  ngOnInit(): void {
    if (this.exportacaoId) {
      this.carregar(this.exportacaoId);
    } else {
      this.notFound = true;
      this.loading = false;
    }
  }

  private carregar(id: string): void {
    this.loading = true;
    this.notFound = false;
    this.exportacaoService.getExportacaoById(id).subscribe({
      next: (e) => {
        this.loading = false;
        if (!e) {
          this.notFound = true;
          return;
        }
        this.exportacao = e;
        this.montarAbas(e);
      },
      error: (err) => {
        this.loading = false;
        this.notFound = true;
        this.notify(mensagemErro(err, 'exportações', 'Exportação não encontrada.'));
      }
    });
  }

  private montarAbas(e: ExportacaoCompleta): void {
    const x = e as unknown as Record<string, string | null | undefined>;
    const t: { status: string; date: string; location?: string | null; description?: string }[] = [];
    if (e.created_at) t.push({ status: 'Criada', date: String(e.created_at), description: `Origem: ${e.origem ?? 'MANUAL'}` });
    if (x['etd']) t.push({ status: 'ETD previsto', date: String(x['etd']), location: x['port_origin'], description: x['vessel_name'] ? `Navio ${x['vessel_name']}` : undefined });
    if (e.shipped_at) t.push({ status: 'Embarcada', date: String(e.shipped_at), location: x['port_origin'] });
    if (x['eta']) t.push({ status: 'ETA previsto', date: String(x['eta']), location: x['port_destination'], description: x['embarque_status'] ? `Embarque ${x['embarque_status']}` : undefined });
    this.trackingData = t.sort((a, b) => new Date(a.date).getTime() - new Date(b.date).getTime());
    this.documentsData = e.documentos ?? [];
    const pend = e.pendencias ?? [];
    this.complianceData = {
      score: e.completion_percentage ?? 0,
      description: pend.length === 0
        ? 'Nenhuma pendência documental ou de prazo.'
        : `${pend.filter((p) => p.erro).length} pendência(s) bloqueante(s) e ${pend.filter((p) => !p.erro).length} aviso(s).`,
      checks: [
        ...this.documentsData.map((d) => ({ name: d.document_name, description: d.detail, passed: d.status === 'Approved' })),
        ...pend.map((p) => ({ name: p.mensagem, description: `${p.tipo} · ${p.severidade}`, passed: false }))
      ]
    };
  }

  formatCurrency(amount: number, currency: string = 'USD'): string {
    return new Intl.NumberFormat('pt-BR', { style: 'currency', currency }).format(amount ?? 0);
  }

  formatDate(date: Date | string | null | undefined): string {
    if (!date) return '';
    const d = typeof date === 'string' ? new Date(date) : date;
    return d.toLocaleDateString('pt-BR');
  }

  formatDateTime(date: Date | string | null | undefined): string {
    if (!date) return '';
    const d = typeof date === 'string' ? new Date(date) : date;
    return d.toLocaleString('pt-BR');
  }

  formatQuantity(quantity: number, unit: string): string {
    return `${(quantity ?? 0).toLocaleString('pt-BR')} ${unit}`;
  }

  getStatusChipClass(status: string): string {
    return `status-${(status ?? '').toLowerCase().replace(/\s+/g, '-')}`;
  }

  getComplianceChipClass(status: string): string {
    return `compliance-${(status ?? '').toLowerCase()}`;
  }

  getRiskScoreClass(score: number): string {
    if (score <= 30) return 'low-risk';
    if (score <= 70) return 'medium-risk';
    return 'high-risk';
  }

  getProgressPercentage(): number {
    return this.exportacao?.completion_percentage || 0;
  }

  getProgressColor(): string {
    const percentage = this.getProgressPercentage();
    if (percentage <= 30) return 'warn';
    if (percentage <= 70) return 'accent';
    return 'primary';
  }

  private notify(message: string, action: string = 'OK'): void {
    this.snackBar.open(message, action, { duration: 5000 });
  }

  /** Abre o módulo onde o documento é emitido/consultado. */
  abrirDocumento(doc: DocumentoResumo): void {
    const rota: Record<string, string> = {
      'Invoice': 'documentos/invoice',
      'Packing List': 'documentos/packing-list',
      'DU-E': 'documentos/due',
      'Bill of Lading': 'documentos/bill-of-lading',
      'Certificate': 'documentos/certificados'
    };
    this.dialogRef?.close();
    this.router.navigate(['/home-logged/' + (rota[doc.document_type] ?? 'documentos/invoice')]);
  }

  registrarDue(): void {
    this.dialogRef?.close();
    this.router.navigate(['/home-logged/documentos/due']);
  }

  revalidateCompliance(): void {
    if (this.exportacaoId) {
      this.carregar(this.exportacaoId);
      this.notify('Pendências recalculadas');
    }
  }

  runAIAnalysis(): void {
    if (!this.exportacao) return;
    this.loading = true;
    this.exportacaoService
      .processAIQuery(
        'Analise esta exportação: riscos, pendências mais urgentes e próximos passos recomendados.',
        this.exportacao.export_id
      )
      .subscribe({
        next: (msgs) => {
          this.loading = false;
          this.aiAnalysis = { resposta: msgs[0]?.message ?? '', origem: 'IA' };
        },
        error: (err) => {
          this.loading = false;
          this.notify(mensagemErro(err, 'IA'));
        }
      });
  }

  onClose(): void {
    if (this.isDialog && this.dialogRef) {
      this.dialogRef.close();
    } else {
      this.router.navigate(['/home-logged/exportacoes/gerenciar']);
    }
  }

  onEdit(): void {
    if (this.isDialog && this.dialogRef) {
      this.dialogRef.close({ action: 'edit', exportacao: this.exportacao });
    } else if (this.exportacao) {
      this.router.navigate(['/home-logged/exportacao/editar', this.exportacao.export_id]);
    }
  }

  trackByDocumentId(index: number, item: DocumentoResumo): string {
    return item.document_name;
  }

  trackByTrackingIndex(index: number): number {
    return index;
  }
}
