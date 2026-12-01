import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { DUE_SERVICE } from './due-service.token';
import { IDueService } from './due-service.interface';
import { filenameFromDisposition } from './due-http.service';

describe('DueHttpService', () => {
  let svc: IDueService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideZonelessChangeDetection(), provideHttpClient(), provideHttpClientTesting()]
    });
    svc = TestBed.inject(DUE_SERVICE);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('GET lista envia só filtros preenchidos', () => {
    svc.listar({ status: 'RASCUNHO', pais: '', q: ' soja ' }).subscribe();
    const req = http.expectOne(r => r.url === '/bff/due');
    expect(req.request.params.get('status')).toBe('RASCUNHO');
    expect(req.request.params.get('q')).toBe('soja');
    expect(req.request.params.has('pais')).toBe(false);
    req.flush([]);
  });

  it('POST da-exportacao e status', () => {
    svc.criarDaExportacao('e1').subscribe();
    expect(http.expectOne('/bff/due/da-exportacao/e1').request.method).toBe('POST');
    svc.alterarStatus('d1', { status: 'ENVIADO', numeroOficial: '26BR0001' }).subscribe();
    const req = http.expectOne('/bff/due/d1/status');
    expect(req.request.body).toEqual({ status: 'ENVIADO', numeroOficial: '26BR0001' });
  });

  it('upload multipart com file e docType', () => {
    svc.enviarDocumento('d1', new File(['x'], 'a.pdf'), 'COMMERCIAL_INVOICE').subscribe();
    const req = http.expectOne('/bff/due/d1/documentos');
    expect((req.request.body as FormData).get('docType')).toBe('COMMERCIAL_INVOICE');
    expect((req.request.body as FormData).get('file')).toBeTruthy();
  });

  it('download usa nome do Content-Disposition', () => {
    let name = '';
    svc.pdf('d1').subscribe(d => (name = d.filename));
    http.expectOne('/bff/due/d1/pdf').flush(new Blob(['x']), {
      headers: { 'Content-Disposition': 'attachment; filename="due-BR1.pdf"' }
    });
    expect(name).toBe('due-BR1.pdf');
  });

  it('filenameFromDisposition faz fallback', () => {
    expect(filenameFromDisposition(null, 'x.pdf')).toBe('x.pdf');
    expect(filenameFromDisposition("attachment; filename*=UTF-8''a%20b.xml", 'x')).toBe('a b.xml');
  });
});
