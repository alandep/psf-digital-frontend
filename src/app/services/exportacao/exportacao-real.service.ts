import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, of } from 'rxjs';
import { map, catchError } from 'rxjs/operators';
import {
  IExportacaoService,
  ExportacaoCompleta,
  PainelExportacoes,
  SalvarExportacaoPayload,
  ValidacaoExportacao
} from './exportacao-service.interface';
import { ResultadoPreenchimentoIa } from '../../shared/components/preencher-com-ia/preencher-com-ia.component';
import { environment } from '../../../environments/environment';
import { Exportacao, ExportacaoFilterOptions, AIAssistantMessage } from '../../../types/exportacao';

interface ExportacaoView {
  id: string;
  reference?: string;
  status?: string;
  destinationCountry?: string;
  incoterm?: string;
  currency?: string;
  totalAmount?: number;
  totalCost?: number;
  shipped?: boolean;
  shippedAt?: string;
}

/**
 * Exportações no backend real (BFF /bff/exportacoes). Lista, detalhe e painel vêm consolidados do servidor
 * (importador, produtos, embarque, DU-E, documentos e pendências calculadas). Integrações regulatórias são
 * somente leitura: o status Siscomex reflete a DU-E registrada no módulo de documentos.
 */
@Injectable({ providedIn: 'root' })
export class ExportacaoRealService implements IExportacaoService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/exportacoes`;

  private mapStatus(status?: string): Exportacao['export_status'] {
    switch ((status || '').toUpperCase()) {
      case 'CONFIRMADA':
        return 'Approved';
      case 'CANCELADA':
        return 'Cancelled';
      default:
        return 'Draft';
    }
  }

  /** Resposta curta das operações de agregado (confirmar/embarcar/criar/editar). */
  private fromView(v: ExportacaoView): Exportacao {
    return {
      export_id: v.id,
      export_number: v.reference ?? v.id,
      destination_country: v.destinationCountry ?? '',
      incoterm: (v.incoterm as Exportacao['incoterm']) ?? 'FOB',
      currency: (v.currency as Exportacao['currency']) ?? 'USD',
      total_value: v.totalAmount ?? 0,
      total_cost: v.totalCost ?? undefined,
      export_status: this.mapStatus(v.status),
      shipped: v.shipped ?? false,
      shipped_at: v.shippedAt ? new Date(v.shippedAt) : undefined
    } as Exportacao;
  }

  private body(e: Partial<Exportacao>) {
    return {
      destinationCountry: e.destination_country ?? '',
      incoterm: e.incoterm ?? 'FOB',
      currency: e.currency ?? 'USD',
      customerId: e.customer_id ?? null,
      totalCost: e.total_cost ?? null,
      itens: (e.items ?? []).map((it) => ({
        productId: it.product_id,
        description: it.product_name ?? it.product_description ?? '',
        quantity: it.quantity,
        unitPrice: it.unit_price
      }))
    };
  }

  getExportacoes(filters?: ExportacaoFilterOptions): Observable<ExportacaoCompleta[]> {
    return this.http.get<ExportacaoCompleta[]>(`${this.api}/painel/lista`).pipe(
      map((lista) => {
        const f = filters ?? {};
        const txt = (v: unknown) => String(v ?? '').toLowerCase();
        return (lista ?? []).filter(
          (e) =>
            (!f.export_status || e.export_status === f.export_status) &&
            (!f.compliance_status || e.compliance_status === f.compliance_status) &&
            (!f.destination_country || txt(e.destination_country).includes(txt(f.destination_country))) &&
            (!f.product_name || txt(e.product_name).includes(txt(f.product_name))) &&
            (!f.importer_name || txt(e.importer_name).includes(txt(f.importer_name))) &&
            (f.ai_risk_score_min == null || String(f.ai_risk_score_min) === '' || e.ai_risk_score >= Number(f.ai_risk_score_min)) &&
            (f.ai_risk_score_max == null || String(f.ai_risk_score_max) === '' || e.ai_risk_score <= Number(f.ai_risk_score_max)) &&
            (!f.date_range_start || new Date(e.created_at) >= new Date(f.date_range_start)) &&
            (!f.date_range_end || new Date(e.created_at) <= new Date(f.date_range_end))
        );
      })
    );
  }

  getExportacaoById(id: string): Observable<ExportacaoCompleta | null> {
    return this.http.get<ExportacaoCompleta>(`${this.api}/${encodeURIComponent(id)}/completa`);
  }

  createExportacao(exportacao: Partial<Exportacao>): Observable<Exportacao> {
    return this.http.post<ExportacaoView>(this.api, this.body(exportacao)).pipe(map((v) => this.fromView(v)));
  }

  updateExportacao(id: string, exportacao: Partial<Exportacao>): Observable<Exportacao> {
    return this.http
      .put<ExportacaoView>(`${this.api}/${encodeURIComponent(id)}`, this.body(exportacao))
      .pipe(map((v) => this.fromView(v)));
  }

  /** Cancelamento: DELETE /bff/exportacoes/{id} → 204. */
  deleteExportacao(id: string): Observable<boolean> {
    return this.http.delete<void>(`${this.api}/${encodeURIComponent(id)}`).pipe(
      map(() => true),
      catchError(() => of(false))
    );
  }

  marcarEmbarcado(id: string): Observable<Exportacao> {
    return this.http
      .post<ExportacaoView>(`${this.api}/${encodeURIComponent(id)}/embarcar`, {})
      .pipe(map((v) => this.fromView(v)));
  }

  confirmarExportacao(id: string): Observable<Exportacao> {
    return this.http
      .post<ExportacaoView>(`${this.api}/${encodeURIComponent(id)}/confirmar`, {})
      .pipe(map((v) => this.fromView(v)));
  }

  getDashboardData(): Observable<PainelExportacoes> {
    return this.http.get<PainelExportacoes>(`${this.api}/painel`);
  }

  salvarCompleta(id: string | null, payload: SalvarExportacaoPayload): Observable<{ export_id: string; export_number: string }> {
    return id
      ? this.http.put<{ export_id: string; export_number: string }>(`${this.api}/${encodeURIComponent(id)}/completa`, payload)
      : this.http.post<{ export_id: string; export_number: string }>(`${this.api}/completa`, payload);
  }

  validateExportacao(exportId: string): Observable<ValidacaoExportacao> {
    return this.http.get<ValidacaoExportacao>(`${this.api}/${encodeURIComponent(exportId)}/validacao`);
  }

  processAIQuery(query: string, contextExportId?: string): Observable<AIAssistantMessage[]> {
    return this.http
      .post<{ resposta: string; origem: string; aviso?: string }>(`${this.api}/assistente`, {
        pergunta: query,
        exportId: contextExportId ?? null
      })
      .pipe(
        map((r) => [
          {
            id: `${Date.now()}`,
            type: 'assistant' as const,
            message: r.aviso ? `${r.resposta}\n\n(${r.aviso})` : r.resposta,
            timestamp: new Date()
          }
        ])
      );
  }

  preencherPorTexto(texto: string): Observable<ResultadoPreenchimentoIa> {
    return this.http.post<ResultadoPreenchimentoIa>(`${this.api}/ia/texto`, { texto });
  }

  preencherPorDocumento(file: File): Observable<ResultadoPreenchimentoIa> {
    const fd = new FormData();
    fd.append('file', file);
    return this.http.post<ResultadoPreenchimentoIa>(`${this.api}/ia/documento`, fd);
  }
}
