import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';
import { InstrumentStatus, InstrumentType, TradeFinanceInstrument, TradeFinanceKPIs } from '../../../types/trade-finance';
import { ResultadoPreenchimentoIa } from '../../shared/components/preencher-com-ia/preencher-com-ia.component';

export interface TradeFinanceOpcoes {
  tipos: InstrumentType[];
  status: InstrumentStatus[];
  moedas: string[];
  empresas: { id: string; nome: string; extra: string | null }[];
  clientes: { id: string; nome: string; extra: string | null }[];
  contratos: { id: string; nome: string; extra: string | null }[];
  bancos: string[];
}

/** Corpo de POST/PUT (datas ISO yyyy-MM-dd). */
export interface TradeFinanceEntrada {
  instrumentNumber: string;
  type: InstrumentType;
  bank: string;
  advisingBank: string | null;
  confirmingBank: string | null;
  legalEntityId: string;
  customerId: string;
  value: number;
  currency: string;
  issueDate: string;
  expiryDate: string;
  contractId: string | null;
  incoterm: string | null;
  portOfLoading: string | null;
  portOfDischarge: string | null;
  partialShipment: boolean;
  transhipment: boolean;
  documentsRequired: string[];
  description: string | null;
  version?: number;
}

export type InstrumentoTf = TradeFinanceInstrument & {
  legalEntityId?: string;
  customerId?: string;
  contractId?: string | null;
  statusRegistrado?: InstrumentStatus;
  version?: number;
};

/** Trade Finance no backend real (BFF /bff/financeiro/trade-finance). */
@Injectable({ providedIn: 'root' })
export class TradeFinanceHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/financeiro/trade-finance`;
  private readonly erro = tratarErro('o trade finance', 'Instrumento não encontrado.');

  listar(): Observable<InstrumentoTf[]> {
    return this.http.get<InstrumentoTf[]>(this.api).pipe(catchError(this.erro));
  }

  detalhe(id: string): Observable<InstrumentoTf> {
    return this.http.get<InstrumentoTf>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro));
  }

  opcoes(): Observable<TradeFinanceOpcoes> {
    return this.http.get<TradeFinanceOpcoes>(`${this.api}/opcoes`).pipe(catchError(this.erro));
  }

  salvar(id: string | null, e: TradeFinanceEntrada): Observable<InstrumentoTf> {
    return (id ? this.http.put<InstrumentoTf>(`${this.api}/${encodeURIComponent(id)}`, e) : this.http.post<InstrumentoTf>(this.api, e)).pipe(
      catchError(this.erro)
    );
  }

  mudarStatus(id: string, status: InstrumentStatus, detalhes: string | null): Observable<InstrumentoTf> {
    return this.http.post<InstrumentoTf>(`${this.api}/${encodeURIComponent(id)}/status`, { status, detalhes }).pipe(catchError(this.erro));
  }

  emendar(id: string, descricao: string, novoValor: number | null, novoVencimento: string | null): Observable<InstrumentoTf> {
    return this.http
      .post<InstrumentoTf>(`${this.api}/${encodeURIComponent(id)}/emendas`, { descricao, novoValor, novoVencimento })
      .pipe(catchError(this.erro));
  }

  excluir(id: string): Observable<void> {
    return this.http.delete<void>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro));
  }

  iaTexto(texto: string): Observable<ResultadoPreenchimentoIa> {
    return this.http.post<ResultadoPreenchimentoIa>(`${this.api}/ia/texto`, { texto });
  }

  iaDocumento(file: File): Observable<ResultadoPreenchimentoIa> {
    const fd = new FormData();
    fd.append('file', file);
    return this.http.post<ResultadoPreenchimentoIa>(`${this.api}/ia/documento`, fd);
  }

  /** KPIs da lista real: LCs ativas, valor das LCs ativas em USD, cobranças pendentes e vencendo em 30 dias. */
  static kpis(l: TradeFinanceInstrument[]): TradeFinanceKPIs {
    const hoje = new Date();
    const lim = new Date(hoje.getTime() + 30 * 86_400_000);
    const lcs = l.filter((i) => (i.type === 'LC' || i.type === 'SBLC') && i.status === 'ATIVA');
    return {
      lcsAtivas: lcs.length,
      valorTotalLCs: lcs.filter((i) => i.currency === 'USD').reduce((s, i) => s + Number(i.value), 0),
      cobrancasPendentes: l.filter((i) => i.type === 'COBRANCA_DOCUMENTARIA' && ['PENDENTE', 'EM_NEGOCIACAO', 'ATIVA'].includes(i.status)).length,
      instrumentosVencendo: l.filter((i) => {
        const d = new Date(String(i.expiryDate) + 'T00:00:00');
        return ['ATIVA', 'PENDENTE', 'EM_NEGOCIACAO'].includes(i.status) && d >= hoje && d <= lim;
      }).length
    };
  }
}
