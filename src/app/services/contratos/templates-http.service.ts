import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';
import { ContractTemplate, TemplateFilters, TemplateValidationResult } from '../../../types/contractTemplates';

/** POST /bff/contratos/templates/ia/risco: regras + Gemini (source IA+REGRAS ou REGRAS). */
export interface AnaliseRiscoTemplate {
  risk_score?: number;
  risk_level?: string;
  factors?: string[];
  recommendations?: string[];
  missing_clauses?: string[];
  source: 'IA+REGRAS' | 'REGRAS' | string;
  aviso?: string;
  [k: string]: unknown;
}

/** Templates de contrato no backend real (BFF /bff/contratos/templates, RBAC contratos/templates). */
@Injectable({ providedIn: 'root' })
export class TemplatesHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/contratos/templates`;
  private readonly erro = tratarErro('os templates de contrato', 'Template não encontrado.');

  getTemplates(filters?: Partial<TemplateFilters>): Observable<ContractTemplate[]> {
    return this.http.post<ContractTemplate[]>(`${this.api}/consulta`, filters ?? {}).pipe(catchError(this.erro));
  }

  getTemplate(id: string): Observable<ContractTemplate> {
    return this.http.get<ContractTemplate>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro));
  }

  getTemplateHistory(id: string): Observable<Record<string, unknown>[]> {
    return this.http.get<Record<string, unknown>[]>(`${this.api}/${encodeURIComponent(id)}/historico`).pipe(catchError(this.erro));
  }

  createTemplate(t: Partial<ContractTemplate>): Observable<ContractTemplate> {
    return this.http.post<ContractTemplate>(this.api, t).pipe(catchError(this.erro));
  }

  updateTemplate(id: string, t: Partial<ContractTemplate>): Observable<ContractTemplate> {
    return this.http.put<ContractTemplate>(`${this.api}/${encodeURIComponent(id)}`, t).pipe(catchError(this.erro));
  }

  deleteTemplate(id: string): Observable<void> {
    return this.http.delete<void>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro));
  }

  duplicateTemplate(id: string, name: string): Observable<ContractTemplate> {
    return this.http
      .post<ContractTemplate>(`${this.api}/${encodeURIComponent(id)}/duplicar`, { name })
      .pipe(catchError(this.erro));
  }

  createVersion(id: string): Observable<ContractTemplate> {
    return this.http.post<ContractTemplate>(`${this.api}/${encodeURIComponent(id)}/versao`, {}).pipe(catchError(this.erro));
  }

  validateTemplate(t: Partial<ContractTemplate>): Observable<TemplateValidationResult> {
    return this.http.post<TemplateValidationResult>(`${this.api}/validacao`, t).pipe(catchError(this.erro));
  }

  analyzeRisk(t: Partial<ContractTemplate>): Observable<AnaliseRiscoTemplate> {
    return this.http.post<AnaliseRiscoTemplate>(`${this.api}/ia/risco`, t).pipe(catchError(this.erro));
  }

  generateContractText(t: Partial<ContractTemplate>): Observable<{ text: string; source: string }> {
    return this.http.post<{ text: string; source: string }>(`${this.api}/ia/texto`, t).pipe(catchError(this.erro));
  }
}
