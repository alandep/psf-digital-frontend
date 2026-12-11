import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { catchError, map } from 'rxjs/operators';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';
import {
  AILotScore,
  Armazem,
  KPIMetrics,
  Lote,
  LoteEntrada,
  LoteStatus,
  LotesReferencias,
  MovementType,
  QualityInspection,
  QualityInspectionInput,
  StockMovement
} from '../../../types/lotes';

interface MovimentoDto {
  id: string;
  loteId: string;
  tipo: MovementType;
  deStatus: LoteStatus | null;
  paraStatus: LoteStatus;
  quantidade: number;
  usuarioId: string | null;
  usuarioNome: string | null;
  notas: string | null;
  em: string;
}

interface InspecaoDto {
  id: string;
  loteId: string;
  umidade: number | null;
  impureza: number | null;
  proteina: number | null;
  ph: number | null;
  pesoHl: number | null;
  temperatura: number | null;
  cor: string | null;
  odor: string | null;
  pragas: boolean;
  laudo: string | null;
  inspetor: string | null;
  em: string;
}

/** Controle de Lotes no backend real (BFF /bff/lotes, RBAC lotes/controle). */
@Injectable({ providedIn: 'root' })
export class LotesHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/lotes`;
  private readonly erro = tratarErro('os lotes', 'Lote não encontrado.');

  getLotes(): Observable<Lote[]> {
    return this.http.get<Lote[]>(this.api).pipe(catchError(this.erro));
  }

  getLoteById(id: string): Observable<Lote> {
    return this.http.get<Lote>(`${this.api}/${encodeURIComponent(id)}`).pipe(catchError(this.erro));
  }

  referencias(): Observable<LotesReferencias> {
    return this.http.get<LotesReferencias>(`${this.api}/referencias`).pipe(catchError(this.erro));
  }

  createLote(e: LoteEntrada): Observable<Lote> {
    return this.http.post<Lote>(this.api, e).pipe(catchError(this.erro));
  }

  updateLote(id: string, e: LoteEntrada): Observable<Lote> {
    return this.http.put<Lote>(`${this.api}/${encodeURIComponent(id)}`, e).pipe(catchError(this.erro));
  }

  blockLote(id: string, notes: string, quarentena = false): Observable<Lote> {
    return this.http
      .post<Lote>(`${this.api}/${encodeURIComponent(id)}/bloquear`, { notes, quarentena })
      .pipe(catchError(this.erro));
  }

  unblockLote(id: string, notes: string): Observable<Lote> {
    return this.http
      .post<Lote>(`${this.api}/${encodeURIComponent(id)}/desbloquear`, { notes })
      .pipe(catchError(this.erro));
  }

  reserveLote(id: string, quantity: number, destination: string): Observable<Lote> {
    return this.http
      .post<Lote>(`${this.api}/${encodeURIComponent(id)}/reservar`, { quantity, destination })
      .pipe(catchError(this.erro));
  }

  vincularExportacao(id: string, exportId: string): Observable<Lote> {
    return this.http
      .post<Lote>(`${this.api}/${encodeURIComponent(id)}/exportacao`, { exportId })
      .pipe(catchError(this.erro));
  }

  getMovementHistory(loteId: string): Observable<StockMovement[]> {
    return this.http.get<MovimentoDto[]>(`${this.api}/${encodeURIComponent(loteId)}/movimentos`).pipe(
      map((l) =>
        (l ?? []).map((m) => ({
          id: m.id,
          loteId: m.loteId,
          movementType: m.tipo,
          fromStatus: m.deStatus,
          toStatus: m.paraStatus,
          quantity: Number(m.quantidade ?? 0),
          userId: m.usuarioId,
          userName: m.usuarioNome,
          timestamp: m.em,
          notes: m.notas
        }))
      ),
      catchError(this.erro)
    );
  }

  getQualityInspections(loteId: string): Observable<QualityInspection[]> {
    return this.http
      .get<InspecaoDto[]>(`${this.api}/${encodeURIComponent(loteId)}/inspecoes`)
      .pipe(map((l) => (l ?? []).map((i) => this.inspecao(i))), catchError(this.erro));
  }

  saveQualityInspection(loteId: string, e: QualityInspectionInput): Observable<QualityInspection> {
    return this.http
      .post<InspecaoDto>(`${this.api}/${encodeURIComponent(loteId)}/inspecoes`, e)
      .pipe(map((i) => this.inspecao(i)), catchError(this.erro));
  }

  getAIInsights(loteId: string): Observable<AILotScore> {
    return this.http.get<AILotScore>(`${this.api}/${encodeURIComponent(loteId)}/insights`).pipe(catchError(this.erro));
  }

  criarArmazem(nome: string, cidade: string | null, uf: string | null, capacidadeT: number | null): Observable<Armazem> {
    return this.http
      .post<Armazem>(`${this.api}/armazens`, { nome, cidade, uf, capacidadeT })
      .pipe(catchError(this.erro));
  }

  /** KPIs calculados da lista real (vencimento em até 30 dias, lotes não esgotados). */
  static kpis(lotes: Lote[]): KPIMetrics {
    const hoje = new Date();
    hoje.setHours(0, 0, 0, 0);
    const limite = new Date(hoje.getTime() + 30 * 86_400_000);
    const ativos = lotes.filter((l) => l.status !== 'ESGOTADO');
    const vencendo = ativos.filter((l) => {
      if (!l.expiryDate) return false;
      const d = new Date(l.expiryDate + 'T00:00:00');
      return d >= hoje && d <= limite;
    });
    return {
      totalAvailableQty: lotes
        .filter((l) => l.status === 'DISPONIVEL' || l.status === 'RESERVADO')
        .reduce((s, l) => s + Number(l.availableQuantity || 0), 0),
      blockedCount: lotes.filter((l) => l.status === 'BLOQUEADO' || l.status === 'QUARENTENA').length,
      expiringSoonCount: vencendo.length,
      avgAIScore: ativos.length ? Math.round(ativos.reduce((s, l) => s + (l.aiScore || 0), 0) / ativos.length) : 0
    };
  }

  private inspecao(i: InspecaoDto): QualityInspection {
    return {
      id: i.id,
      loteId: i.loteId,
      humidity: i.umidade,
      impurity: i.impureza,
      protein: i.proteina,
      pH: i.ph,
      weight: i.pesoHl,
      temperature: i.temperatura,
      color: i.cor,
      odor: i.odor,
      pestPresence: i.pragas,
      labResults: i.laudo,
      inspectedBy: i.inspetor,
      inspectedAt: i.em
    };
  }
}
