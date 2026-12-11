import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { csrfInterceptor } from './csrf.interceptor';

describe('csrfInterceptor (cross-site: token pelo cabeçalho de resposta)', () => {
  let http: HttpClient;
  let ctrl: HttpTestingController;
  const API = 'https://eip-backend.example.run.app';

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withInterceptors([csrfInterceptor])), provideHttpClientTesting()]
    });
    http = TestBed.inject(HttpClient);
    ctrl = TestBed.inject(HttpTestingController);
  });

  afterEach(() => ctrl.verify());

  it('captura X-XSRF-TOKEN de uma resposta /bff e envia no POST seguinte', () => {
    http.get(`${API}/bff/auth/me`).subscribe();
    ctrl.expectOne(`${API}/bff/auth/me`).flush({}, { headers: { 'X-XSRF-TOKEN': 'tok-123' } });

    http.post(`${API}/bff/super-admin/convites`, {}).subscribe();
    const req = ctrl.expectOne(`${API}/bff/super-admin/convites`);
    expect(req.request.headers.get('X-XSRF-TOKEN')).toBe('tok-123');
    req.flush({});
  });

  it('não envia o token para URLs fora do /bff', () => {
    http.post('https://outro.example.com/x', {}).subscribe();
    const req = ctrl.expectOne('https://outro.example.com/x');
    expect(req.request.headers.has('X-XSRF-TOKEN')).toBeFalse();
    req.flush({});
  });
});
