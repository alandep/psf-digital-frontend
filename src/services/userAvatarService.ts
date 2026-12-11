import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { BehaviorSubject, Observable, catchError, map, of, tap } from 'rxjs';
import { environment } from '../environments/environment';

/** Perfil do usuário autenticado (GET/PUT /bff/conta/perfil). */
export interface ContaPerfil {
  nome: string; email: string; telefone: string | null; cargo: string | null; departamento: string | null; empresa: string | null;
  perfilAcesso: string | null; tema: 'LIGHT' | 'DARK'; mfaAtivo: boolean; ultimoLogin: string | null; criadoEm: string | null; temFoto: boolean;
}

/**
 * Foto e tema do usuário, persistidos no backend (foto no Cloud Storage, servida por URL assinada via
 * GET /bff/conta/foto). `avatar$` emite a URL da foto ou null; o cabeçalho e o Meu Perfil assinam o mesmo fluxo.
 */
@Injectable({ providedIn: 'root' })
export class UserAvatarService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/conta`;
  private readonly subject = new BehaviorSubject<string | null>(null);
  readonly avatar$ = this.subject.asObservable();
  private carregado = false;

  constructor() {
    this.carregar().subscribe();
  }

  /** Carrega o perfil (uma vez por sessão do app) e aplica foto e tema. */
  carregar(forcar = false): Observable<ContaPerfil | null> {
    if (this.carregado && !forcar) { return of(null); }
    return this.http.get<ContaPerfil>(`${this.api}/perfil`).pipe(
      tap((p) => { this.carregado = true; this.aplicar(p); }),
      catchError(() => of(null)));
  }

  aplicar(p: ContaPerfil): void {
    this.subject.next(p.temFoto ? `${this.api}/foto?v=${Date.now()}` : null);
    UserAvatarService.aplicarTema(p.tema === 'DARK');
  }

  enviarFoto(file: File): Observable<ContaPerfil> {
    const fd = new FormData();
    fd.append('file', file, file.name);
    return this.http.post<ContaPerfil>(`${this.api}/foto`, fd).pipe(tap((p) => this.aplicar(p)));
  }

  removerFoto(): Observable<ContaPerfil> {
    return this.http.delete<ContaPerfil>(`${this.api}/foto`).pipe(tap((p) => this.aplicar(p)));
  }

  /** Compatibilidade: limpa a foto exibida (logout). */
  clearAvatar(): void { this.subject.next(null); this.carregado = false; }

  getAvatar(): Observable<string | null> { return this.avatar$.pipe(map((v) => v)); }

  static aplicarTema(escuro: boolean): void {
    try { localStorage.setItem('eip-dark-mode', String(escuro)); } catch { /* storage indisponível */ }
    document.body.classList.toggle('dark-mode', escuro);
  }
}
