import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { RouterModule } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { CookieConsentService } from '../../../../services/cookieConsentService';
import { environment } from '../../../../environments/environment';

/** Rodapé do site público. Dados da empresa vêm de /bff/public/settings (sem dado, a linha não aparece). */
@Component({
  selector: 'app-public-footer',
  standalone: true,
  imports: [CommonModule, RouterModule, MatIconModule],
  template: `
    <footer class="pf">
      <div class="pf-glow" aria-hidden="true"></div>
      <div class="pf-inner">
        <div class="pf-brand">
          <a class="brand" routerLink="/home">
            <img src="icon-192.png" alt="" width="44" height="44" />
            <span><strong>EIP</strong><small>Export Intelligence Platform</small></span>
          </a>
          <p class="mission">Simplificar e potencializar a exportação brasileira com tecnologia e inteligência.</p>
          <ul class="values">
            @for (v of valores; track v) { <li>{{ v }}</li> }
          </ul>
        </div>

        <nav class="col" aria-label="Produto">
          <h5>Produto</h5>
          <a routerLink="/product">Exportações</a>
          <a routerLink="/product">AI Hub</a>
          <a routerLink="/product">Compliance</a>
          <a routerLink="/product">Logística</a>
          <a routerLink="/product">Financeiro</a>
          <a routerLink="/precos">Planos e preços</a>
        </nav>
        <nav class="col" aria-label="Empresa">
          <h5>Empresa</h5>
          <a routerLink="/about">Sobre o EIP</a>
          <a routerLink="/security">Segurança</a>
          <a routerLink="/trust">Central de Confiança</a>
          <a routerLink="/legal/privacidade">Privacidade</a>
          <a routerLink="/legal/termos">Termos de Uso</a>
        </nav>
        <nav class="col" aria-label="Recursos">
          <h5>Recursos</h5>
          <a routerLink="/intelligence">EIP Intelligence</a>
          <a routerLink="/official-links">Links oficiais</a>
          <a routerLink="/contact">Contato</a>
          <a routerLink="/login">Entrar no EIP</a>
        </nav>
      </div>

      <div class="legal">
        <div class="legal-left">
          <span>© {{ ano }} EIP — Export Intelligence Platform. Todos os direitos reservados.</span>
          @if (empresa) { <span class="company">{{ empresa }}</span> }
        </div>
        <div class="legal-links">
          <a routerLink="/legal/privacidade">Privacidade</a>
          <a routerLink="/legal/termos">Termos</a>
          <button type="button" (click)="reopenCookies()">Cookies</button>
          <a routerLink="/security">Segurança</a>
        </div>
      </div>
    </footer>
  `,
  styles: [`
    :host { display: block; }
    .pf { position: relative; overflow: hidden; background: var(--eip-navy-950); color: #b9c8e2; font-family: var(--eip-font); }
    .pf-glow {
      position: absolute; inset: -40% -10% auto auto; width: 720px; height: 520px; pointer-events: none;
      background: radial-gradient(closest-side, rgba(56, 189, 248, 0.16), transparent 70%);
    }
    .pf-inner {
      position: relative; max-width: 1200px; margin: 0 auto; padding: 72px 24px 48px;
      display: grid; grid-template-columns: 1.6fr 1fr 1fr 1fr; gap: 40px;
    }
    .brand { display: inline-flex; align-items: center; gap: 12px; text-decoration: none; margin-bottom: 18px; }
    .brand img { width: 44px; height: 44px; border-radius: 12px; box-shadow: 0 10px 24px rgba(30, 111, 242, 0.35); }
    .brand span { display: flex; flex-direction: column; line-height: 1.1; }
    .brand strong { color: #fff; font-size: 1.25rem; font-weight: 800; letter-spacing: -0.02em; }
    .brand small { color: #8ea6cc; font-size: 0.72rem; font-weight: 600; letter-spacing: 0.04em; }
    .mission { margin: 0 0 18px; max-width: 360px; color: #c9d6ec; line-height: 1.6; font-size: 0.95rem; }
    .values { list-style: none; padding: 0; margin: 0; display: flex; flex-wrap: wrap; gap: 8px; max-width: 400px; }
    .values li {
      padding: 5px 10px; border-radius: 999px; font-size: 0.74rem; font-weight: 600;
      color: var(--eip-cyan-300); background: rgba(56, 189, 248, 0.08); border: 1px solid rgba(125, 211, 252, 0.18);
    }
    .col { display: flex; flex-direction: column; gap: 2px; }
    .col h5 { margin: 4px 0 14px; color: #fff; font-size: 0.82rem; font-weight: 700; letter-spacing: 0.12em; text-transform: uppercase; }
    .col a { color: #a9bbd9; text-decoration: none; font-size: 0.92rem; padding: 6px 0; transition: color .15s; }
    .col a:hover { color: #fff; }
    .legal {
      position: relative; max-width: 1200px; margin: 0 auto; padding: 22px 24px 28px;
      border-top: 1px solid rgba(148, 178, 222, 0.14);
      display: flex; flex-wrap: wrap; gap: 12px 24px; align-items: center; justify-content: space-between; font-size: 0.82rem;
    }
    .legal-left { display: flex; flex-direction: column; gap: 4px; color: #8ea6cc; }
    .company { color: #6f87ad; }
    .legal-links { display: flex; gap: 20px; align-items: center; }
    .legal-links a, .legal-links button {
      color: #8ea6cc; text-decoration: none; background: none; border: 0; padding: 0; font: inherit; cursor: pointer;
    }
    .legal-links a:hover, .legal-links button:hover { color: #fff; }
    @media (max-width: 960px) { .pf-inner { grid-template-columns: 1fr 1fr; } .pf-brand { grid-column: 1 / -1; } }
    @media (max-width: 560px) { .pf-inner { grid-template-columns: 1fr; padding-top: 56px; } }
  `],
})
export class PublicFooterComponent implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly cookieConsent = inject(CookieConsentService);

  readonly ano = new Date().getFullYear();
  readonly valores = ['Confiança', 'Segurança', 'Inovação', 'Transparência', 'Eficiência', 'Inteligência', 'Foco no cliente'];
  /** "Razão social · CNPJ · Endereço", só com os dados institucionais configurados. */
  empresa = '';

  ngOnInit(): void {
    this.http.get<{ key: string; value: string }[]>(`${environment.bffBaseUrl}/bff/public/settings`).subscribe({
      next: (l) => {
        const v = (k: string) => (l ?? []).find((s) => s.key === k)?.value?.trim() || '';
        const cnpj = v('COMPANY_CNPJ');
        this.empresa = [v('COMPANY_LEGAL_NAME'), cnpj ? `CNPJ ${cnpj}` : '', v('COMPANY_ADDRESS')].filter(Boolean).join(' · ');
      },
      error: () => (this.empresa = '')
    });
  }

  reopenCookies(): void {
    this.cookieConsent.reopen();
  }
}
