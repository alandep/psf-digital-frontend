import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { INTEGRACOES_SERVICE } from './integracoes-service.token';
import { IIntegracoesService } from './integracoes-service.interface';
import {
  buildLayerViews,
  countIssues,
  isConnected,
  normalizeModelos,
  relativeTime,
  statusVisual,
  toKeyValueRows
} from './integracoes-utils';
import { IntegrationStatusItem } from './integracoes.types';

describe('IntegracoesHttpService', () => {
  let svc: IIntegracoesService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideZonelessChangeDetection(), provideHttpClient(), provideHttpClientTesting()] });
    svc = TestBed.inject(INTEGRACOES_SERVICE);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('GET /status', () => {
    svc.status().subscribe();
    const req = http.expectOne('/bff/integracoes/status');
    expect(req.request.method).toBe('GET');
    req.flush([]);
  });

  it('POST /status/atualizar e /{provider}/testar', () => {
    svc.atualizarStatus().subscribe();
    expect(http.expectOne('/bff/integracoes/status/atualizar').request.method).toBe('POST');
    svc.testar('bacen').subscribe();
    expect(http.expectOne('/bff/integracoes/bacen/testar').request.method).toBe('POST');
  });

  it('credenciais: PUT com corpo e DELETE', () => {
    const body = { environment: 'VALIDATION' as const, roleType: 'IMPEXP', clientId: 'a', clientSecret: 'b' };
    svc.salvarCredenciais(body).subscribe();
    const put = http.expectOne('/bff/integracoes/siscomex/credenciais');
    expect(put.request.method).toBe('PUT');
    expect(put.request.body).toEqual(body);
    svc.removerCredenciais().subscribe();
    expect(http.expectOne('/bff/integracoes/siscomex/credenciais').request.method).toBe('DELETE');
  });

  it('consultas escapam o número e usam os caminhos do contrato', () => {
    svc.consultarDue('25BR/001').subscribe();
    http.expectOne('/bff/integracoes/siscomex/due/25BR%2F001').flush({});
    svc.consultarLpco('E1').subscribe();
    http.expectOne('/bff/integracoes/siscomex/lpco/E1').flush({});
    svc.consultarModeloLpco('E00120').subscribe();
    http.expectOne('/bff/integracoes/siscomex/lpco/modelo/E00120').flush({});
    svc.mapaLpco('E2').subscribe();
    http.expectOne('/bff/integracoes/mapa/lpco/E2').flush({});
    svc.mapaModelos().subscribe();
    http.expectOne('/bff/integracoes/mapa/lpco/modelos').flush([]);
  });

  it('PTAX cotação envia moeda e data', () => {
    svc.ptaxCotacao('USD', '2026-11-24').subscribe();
    const req = http.expectOne((r) => r.url === '/bff/integracoes/bacen/ptax/cotacao');
    expect(req.request.params.get('moeda')).toBe('USD');
    expect(req.request.params.get('data')).toBe('2026-11-24');
    req.flush({});
  });
});

describe('integracoes-utils', () => {
  const item = (status: IntegrationStatusItem['status']): IntegrationStatusItem => ({
    provider: 'SISCOMEX', name: 'x', status, statusLabel: 'x', configured: true
  });

  it('mapeia tom por status', () => {
    expect(statusVisual('CONNECTED').tone).toBe('ok');
    expect(statusVisual('PARTIAL_SUPPORT').tone).toBe('info');
    expect(statusVisual('NOT_TESTED').tone).toBe('info');
    expect(statusVisual('NOT_CONFIGURED').tone).toBe('idle');
    for (const s of ['INVALID_CREDENTIALS', 'UNAUTHORIZED', 'UNAVAILABLE', 'TIMEOUT', 'EXPIRED']) {
      expect(statusVisual(s).tone).toBe('error');
    }
    expect(statusVisual('RATE_LIMITED').tone).toBe('warn');
    expect(statusVisual('QUALQUER').tone).toBe('idle');
  });

  it('só CONNECTED é conectado e conta problemas', () => {
    expect(isConnected(item('CONNECTED'))).toBeTrue();
    expect(isConnected(item('NOT_TESTED'))).toBeFalse();
    expect(countIssues([item('CONNECTED'), item('TIMEOUT'), item('RATE_LIMITED'), item('NOT_CONFIGURED')])).toBe(2);
  });

  it('sempre devolve 4 camadas, ausentes como não executadas', () => {
    const v = buildLayerViews([{ layer: 'CONNECTIVITY', ok: true }, { layer: 'AUTHENTICATION', ok: false, message: 'falha' }]);
    expect(v.map((l) => l.state)).toEqual(['ok', 'fail', 'skipped', 'skipped']);
    expect(v[1].message).toBe('falha');
  });

  it('tempo relativo', () => {
    const now = new Date('2026-11-24T12:00:00Z');
    expect(relativeTime(null, now)).toBe('Nunca testado');
    expect(relativeTime('2026-11-24T11:55:00Z', now)).toBe('há 5 min');
    expect(relativeTime('2026-11-24T09:00:00Z', now)).toBe('há 3 h');
    expect(relativeTime('2026-11-22T12:00:00Z', now)).toBe('há 2 dias');
  });

  it('modelos e linhas chave/valor', () => {
    expect(normalizeModelos({ modelos: [{ codigo: 'E00120', disponivel: true }] }).length).toBe(1);
    expect(normalizeModelos([{ codigo: 'E00104', disponivel: false }]).length).toBe(1);
    const rows = toKeyValueRows({ a: 1, b: { c: 2 }, d: [1, 2] });
    expect(rows.map((r) => r.expandable)).toEqual([false, true, true]);
    expect(rows[2].preview).toBe('2 itens');
  });
});
