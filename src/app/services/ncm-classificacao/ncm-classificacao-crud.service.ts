import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { catchError, map } from 'rxjs/operators';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';
import { NcmClassificacaoApi } from '../../../types/ncm-classificacao-api';
import { NCMClassification, NCMClassificationFilters, NCMClassificationStats } from '../../../types/ncm-classification';
import { ncmParaApi, ncmParaTela } from './ncm-classificacao-mapper';

/**
 * Classificações NCM do Tenant no backend real (GET/POST/DELETE /bff/ncm-classificacoes). Filtros e indicadores são
 * calculados sobre os registros reais.
 */
@Injectable({ providedIn: 'root' })
export class NcmClassificacaoCrudService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/ncm-classificacoes`;
  private readonly erro = tratarErro('as classificações NCM', 'Classificação não encontrada.');

  getClassifications(filters?: NCMClassificationFilters): Observable<NCMClassification[]> {
    return this.http.get<NcmClassificacaoApi[]>(this.api).pipe(
      map((l) => (l ?? []).map(ncmParaTela).filter((c) => NcmClassificacaoCrudService.casa(c, filters))),
      catchError(this.erro)
    );
  }

  getStatistics(): Observable<NCMClassificationStats> {
    return this.getClassifications().pipe(map((l) => NcmClassificacaoCrudService.estatisticas(l)));
  }

  createClassification(c: Partial<NCMClassification>): Observable<NCMClassification> {
    return this.http.post<NcmClassificacaoApi>(this.api, ncmParaApi(c)).pipe(map(ncmParaTela), catchError(this.erro));
  }

  updateClassification(id: string, c: Partial<NCMClassification>): Observable<NCMClassification> {
    return this.http.post<NcmClassificacaoApi>(this.api, { ...ncmParaApi(c), id }).pipe(map(ncmParaTela), catchError(this.erro));
  }

  deleteClassification(id: string): Observable<void> {
    return this.http.delete<void>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro));
  }

  static estatisticas(l: NCMClassification[]): NCMClassificationStats {
    const dia = Date.now() - 86_400_000;
    const comIa = l.filter((c) => c.ai_confidence_score > 0);
    return {
      total_classifications: l.length,
      active_classifications: l.filter((c) => c.status === 'ACTIVE' || c.status === 'APPROVED').length,
      pending_review: l.filter((c) => c.status === 'REVIEW' || c.status === 'PENDING').length,
      ai_generated: l.filter((c) => c.classification_source === 'IA').length,
      manual_classifications: l.filter((c) => c.classification_source === 'MANUAL').length,
      compliance_valid: l.filter((c) => c.compliance_status === 'VALID').length,
      compliance_warnings: l.filter((c) => c.compliance_status === 'WARNING').length,
      compliance_errors: l.filter((c) => c.compliance_status === 'INVALID').length,
      avg_ai_confidence: comIa.length ? Math.round(comIa.reduce((s, c) => s + c.ai_confidence_score, 0) / comIa.length) : 0,
      with_license: l.filter((c) => c.export_license_required).length,
      recent_validations: l.filter((c) => c.updated_at && new Date(c.updated_at).getTime() > dia).length
    };
  }

  static casa(c: NCMClassification, f?: NCMClassificationFilters): boolean {
    if (!f) return true;
    const q = (f.search ?? '').toLowerCase().trim();
    const campos = [c.product_name, c.product_code, c.ncm_code, c.ncm_description];
    if (q && !campos.some((x) => (x ?? '').toLowerCase().includes(q))) return false;
    if (f.commodity_types?.length && !f.commodity_types.includes(c.commodity_type)) return false;
    if (f.compliance_status?.length && !f.compliance_status.includes(c.compliance_status)) return false;
    if (f.classification_source?.length && !f.classification_source.includes(c.classification_source)) return false;
    if (f.status?.length && !f.status.includes(c.status)) return false;
    if (f.ai_confidence_min != null && c.ai_confidence_score < f.ai_confidence_min) return false;
    if (f.ai_confidence_max != null && c.ai_confidence_score > f.ai_confidence_max) return false;
    if (f.requires_license != null && c.export_license_required !== f.requires_license) return false;
    if (f.has_restrictions != null && c.export_restriction !== f.has_restrictions) return false;
    return true;
  }
}
