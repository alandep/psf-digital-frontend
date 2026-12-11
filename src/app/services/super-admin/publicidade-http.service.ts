import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';
import { ResultadoPreenchimentoIa } from '../../shared/components/preencher-com-ia/preencher-com-ia.component';

export interface Anunciante {
  id: string; razaoSocial: string | null; nomeFantasia: string; cnpj: string | null; site: string | null; contatoNome: string | null;
  contatoEmail: string | null; contatoTelefone: string | null; status: 'ACTIVE' | 'INACTIVE'; criadoEm: string | null;
}
export interface Campanha {
  id: string; anuncianteId: string; anunciante: string | null; nome: string; posicionamento: string; inicio: string | null;
  fim: string | null; status: string; urlDestino: string | null; titulo: string | null; descricao: string | null; cta: string | null;
  modelo: 'CPM' | 'CPC' | 'FIXO'; precoUnitario: number; impressoes: number; cliques: number; atualizadoEm: string | null;
}
export interface CampanhaView { c: Campanha; posicionamentoRotulo: string; ctr: number; receita: number; }
export interface PublicidadePainel {
  metricas: { campanhasAtivas: number; impressoes: number; cliques: number; receita: number; ctrMedio: number };
  anunciantes: Anunciante[];
  campanhas: CampanhaView[];
}
export type DadosAnunciante = Omit<Anunciante, 'id' | 'status' | 'criadoEm'>;
export interface DadosCampanha {
  anuncianteId: string; nome: string; posicionamento: string; inicio: string | null; fim: string | null; urlDestino: string;
  titulo: string; descricao: string | null; cta: string | null; modelo: string; precoUnitario: number;
}
export interface AnuncioPublico { id: string; anunciante: string; titulo: string; descricao: string | null; cta: string; url: string; selo: string; }

export const POSICIONAMENTOS = [
  { valor: 'HOME_INTELLIGENCE', rotulo: 'Home → Intelligence' },
  { valor: 'INTELLIGENCE_FEED', rotulo: 'Intelligence → feed' },
  { valor: 'NEWSLETTER', rotulo: 'Newsletter' }
];
export const MODELOS = [
  { valor: 'CPM', rotulo: 'CPM (por mil impressões)' },
  { valor: 'CPC', rotulo: 'CPC (por clique)' },
  { valor: 'FIXO', rotulo: 'Valor fixo pela campanha' }
];

/** Cliente real de Publicidade & Monetização. Sem mock. */
@Injectable({ providedIn: 'root' })
export class PublicidadeHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/cms/publicidade/gestao`;
  private readonly erro = tratarErro('Publicidade', 'Registro não encontrado.');

  painel(): Observable<PublicidadePainel> { return this.http.get<PublicidadePainel>(this.api).pipe(catchError(this.erro)); }
  salvarAnunciante(id: string | null, d: DadosAnunciante): Observable<Anunciante> {
    const r = id ? this.http.put<Anunciante>(`${this.api}/anunciantes/${id}`, d) : this.http.post<Anunciante>(`${this.api}/anunciantes`, d);
    return r.pipe(catchError(this.erro));
  }
  statusAnunciante(id: string, ativo: boolean): Observable<Anunciante> {
    return this.http.post<Anunciante>(`${this.api}/anunciantes/${id}/status`, { ativo }).pipe(catchError(this.erro));
  }
  ocrAnunciante(file: File): Observable<ResultadoPreenchimentoIa> {
    const fd = new FormData();
    fd.append('file', file, file.name);
    return this.http.post<ResultadoPreenchimentoIa>(`${this.api}/anunciantes/ia/documento`, fd).pipe(catchError(this.erro));
  }
  salvarCampanha(id: string | null, d: DadosCampanha): Observable<CampanhaView> {
    const r = id ? this.http.put<CampanhaView>(`${this.api}/campanhas/${id}`, d) : this.http.post<CampanhaView>(`${this.api}/campanhas`, d);
    return r.pipe(catchError(this.erro));
  }
  acao(id: string, acao: 'enviar' | 'ativar' | 'pausar' | 'encerrar'): Observable<CampanhaView> {
    return this.http.post<CampanhaView>(`${this.api}/campanhas/${id}/${acao}`, {}).pipe(catchError(this.erro));
  }
  criativo(anuncianteId: string | null, briefing: string, posicionamento: string):
      Observable<{ titulo: string; descricao: string | null; cta: string | null; origem: string; aviso: string }> {
    return this.http.post<{ titulo: string; descricao: string | null; cta: string | null; origem: string; aviso: string }>(
      `${this.api}/campanhas/ia/criativo`, { anuncianteId, briefing, posicionamento }).pipe(catchError(this.erro));
  }
  /** Anúncio PATROCINADO para áreas públicas do EIP Intelligence (registra a impressão). */
  anuncio(posicionamento: string): Observable<AnuncioPublico | null> {
    return this.http.get<AnuncioPublico | null>(`${environment.bffBaseUrl}/bff/public/anuncios`, { params: { posicionamento } });
  }
  urlClique(a: AnuncioPublico): string { return `${environment.bffBaseUrl}${a.url}`; }
}
