import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';
import { Contract, ContractFilters } from '../../../types/contracts';

/** GET /bff/contratos/opcoes */
export interface ContratoOpcoes {
  statuses: { value: Contract['status']; label: string }[];
  currencies: string[];
  incoterms: { value: string; label: string }[];
  exporters: { id: string; name: string; cnpj?: string | null }[];
}

/** Contratos de exportação no backend real (BFF /bff/contratos, RBAC contratos/novo e contratos/ativos). */
@Injectable({ providedIn: 'root' })
export class ContratosHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/contratos`;
  private readonly erro = tratarErro('os contratos', 'Contrato não encontrado.');

  getContracts(filters?: ContractFilters): Observable<Contract[]> {
    return this.http.post<Contract[]>(`${this.api}/consulta`, filters ?? {}).pipe(catchError(this.erro));
  }

  getContractById(id: string): Observable<Contract> {
    return this.http.get<Contract>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro));
  }

  getFilterOptions(): Observable<ContratoOpcoes> {
    return this.http.get<ContratoOpcoes>(`${this.api}/opcoes`).pipe(catchError(this.erro));
  }

  createContract(c: Partial<Contract>): Observable<Contract> {
    return this.http.post<Contract>(this.api, c).pipe(catchError(this.erro));
  }

  updateContract(id: string, c: Partial<Contract>): Observable<Contract> {
    return this.http.put<Contract>(`${this.api}/${encodeURIComponent(id)}`, c).pipe(catchError(this.erro));
  }

  /** Somente rascunhos; ativos devem ser cancelados. */
  deleteContract(id: string): Observable<void> {
    return this.http.delete<void>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro));
  }

  /** PDF do contrato (template + variáveis preenchidas), gerado no backend. */
  baixarPdf(id: string): Observable<Blob> {
    return this.http
      .get(`${this.api}/${encodeURIComponent(id)}/contrato.pdf`, { responseType: 'blob' })
      .pipe(catchError(this.erro));
  }

  /** Próximos status válidos (DRAFT→ACTIVE/CANCELLED; ACTIVE→CLOSED/CANCELLED). */
  static proximosStatus(atual: Contract['status'] | undefined): Contract['status'][] {
    switch (atual) {
      case 'Draft': return ['Draft', 'Active', 'Cancelled'];
      case 'Active': return ['Active', 'Closed', 'Cancelled'];
      case 'Closed': return ['Closed'];
      case 'Cancelled': return ['Cancelled'];
      default: return ['Draft', 'Active'];
    }
  }
}
