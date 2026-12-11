import { Component, Input } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';

/** Cabeçalho do site público (home, site, preços, produto, segurança etc.). */
@Component({
  selector: 'app-public-header',
  standalone: true,
  imports: [CommonModule, RouterModule, MatIconModule],
  template: `
    <header class="ph" [class.open]="menuOpen">
      <div class="ph-inner">
        <a class="brand" routerLink="/home" aria-label="EIP, página inicial">
          <img src="icon-192.png" alt="" width="38" height="38" />
          <span class="brand-text">
            <strong>EIP</strong>
            <small>Export Intelligence Platform</small>
          </span>
        </a>

        <nav class="nav-center" aria-label="Navegação principal">
          <a routerLink="/product" routerLinkActive="active" (click)="close()">Produto</a>
          <a routerLink="/precos" routerLinkActive="active" (click)="close()">Preços</a>
          <a routerLink="/site" routerLinkActive="active" (click)="close()">Plataforma</a>
          <a routerLink="/intelligence" routerLinkActive="active" (click)="close()">Inteligência</a>
          <a routerLink="/security" routerLinkActive="active" (click)="close()">Segurança</a>
          <div class="nav-mobile-ctas">
            <a class="eip-btn eip-btn--outline eip-btn--block" routerLink="/login" (click)="close()">Entrar</a>
            <a class="eip-btn eip-btn--primary eip-btn--block" routerLink="/signup" (click)="close()">Experimentar grátis</a>
          </div>
        </nav>

        <div class="right">
          @if (statusLabel) {
            <span class="status-pill" [class.warn]="!statusOk" role="status">
              <span class="dot"></span>{{ statusLabel }}
            </span>
          }
          <a class="eip-btn eip-btn--text eip-btn--sm login" routerLink="/login">Entrar</a>
          <a class="eip-btn eip-btn--primary eip-btn--sm cta" routerLink="/signup">Experimentar grátis</a>
          <button type="button" class="menu-btn" (click)="toggle()" [attr.aria-expanded]="menuOpen" aria-label="Abrir menu">
            <mat-icon>{{ menuOpen ? 'close' : 'menu' }}</mat-icon>
          </button>
        </div>
      </div>
    </header>
  `,
  styles: [`
    :host { display: block; position: sticky; top: 0; z-index: 60; }
    .ph {
      background: rgba(255, 255, 255, 0.86);
      backdrop-filter: saturate(180%) blur(14px);
      -webkit-backdrop-filter: saturate(180%) blur(14px);
      border-bottom: 1px solid rgba(11, 27, 51, 0.07);
      font-family: var(--eip-font);
    }
    .ph-inner { max-width: 1200px; margin: 0 auto; padding: 0 24px; height: 72px; display: flex; align-items: center; gap: 28px; }
    .brand { display: flex; align-items: center; gap: 10px; text-decoration: none; flex-shrink: 0; }
    .brand img { width: 38px; height: 38px; border-radius: 10px; box-shadow: 0 6px 16px rgba(13, 71, 161, 0.28); }
    .brand-text { display: flex; flex-direction: column; line-height: 1.05; }
    .brand-text strong { font-size: 1.15rem; font-weight: 800; letter-spacing: -0.02em; color: var(--eip-navy-900); }
    .brand-text small { font-size: 0.68rem; font-weight: 600; letter-spacing: 0.04em; color: var(--eip-muted); }
    .nav-center { display: flex; align-items: center; gap: 4px; margin: 0 auto; }
    .nav-center > a {
      position: relative; padding: 8px 12px; border-radius: 8px;
      color: #33435c; text-decoration: none; font-weight: 600; font-size: 0.92rem; transition: color .15s, background .15s;
    }
    .nav-center > a:hover { color: var(--eip-blue-600); background: rgba(30, 111, 242, 0.06); }
    .nav-center > a.active { color: var(--eip-blue-600); }
    .nav-center > a.active::after {
      content: ''; position: absolute; left: 12px; right: 12px; bottom: -2px; height: 2px; border-radius: 2px;
      background: linear-gradient(90deg, var(--eip-cyan-400), var(--eip-blue-500));
    }
    .nav-mobile-ctas { display: none; }
    .right { display: flex; align-items: center; gap: 8px; flex-shrink: 0; }
    .status-pill {
      display: inline-flex; align-items: center; gap: 8px; padding: 6px 12px; border-radius: 999px;
      font-size: 0.74rem; font-weight: 600; white-space: nowrap;
      color: #166534; background: #ecfdf3; border: 1px solid #c6f0d6;
    }
    .status-pill .dot { width: 8px; height: 8px; border-radius: 50%; background: #22c55e; box-shadow: 0 0 0 3px rgba(34, 197, 94, 0.18); }
    .status-pill.warn { color: #92400e; background: #fffbeb; border-color: #fde68a; }
    .status-pill.warn .dot { background: #f59e0b; box-shadow: 0 0 0 3px rgba(245, 158, 11, 0.2); }
    .menu-btn {
      display: none; width: 42px; height: 42px; border-radius: 10px; border: 1px solid var(--eip-line);
      background: #fff; color: var(--eip-navy-900); cursor: pointer; align-items: center; justify-content: center;
    }
    @media (max-width: 1180px) { .status-pill { display: none; } }
    @media (max-width: 960px) {
      .ph-inner { height: 64px; }
      .brand-text small { display: none; }
      .login, .cta { display: none; }
      .menu-btn { display: inline-flex; }
      .nav-center {
        position: absolute; top: 64px; left: 0; right: 0; margin: 0; flex-direction: column; align-items: stretch; gap: 0;
        background: #fff; border-bottom: 1px solid var(--eip-line); box-shadow: 0 18px 30px rgba(11, 27, 51, 0.10);
        max-height: 0; overflow: hidden; padding: 0 24px; transition: max-height .25s ease, padding .25s ease;
      }
      .ph.open .nav-center { max-height: 520px; padding: 8px 24px 20px; }
      .nav-center > a { padding: 14px 4px; border-radius: 0; border-bottom: 1px solid #eef2f8; }
      .nav-center > a.active::after { display: none; }
      .nav-mobile-ctas { display: grid; gap: 10px; padding-top: 16px; }
    }
  `],
})
export class PublicHeaderComponent {
  /** Texto do selo de status; vazio esconde o selo (ex.: enquanto as chamadas carregam). */
  @Input() statusLabel = '';
  /** true = verde (operando normalmente); false = âmbar (instabilidade). */
  @Input() statusOk = true;
  menuOpen = false;

  toggle(): void { this.menuOpen = !this.menuOpen; }
  close(): void { this.menuOpen = false; }
}
