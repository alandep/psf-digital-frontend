import { Component, OnInit, inject } from '@angular/core';
import { CommonModule, DatePipe, DecimalPipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';

import { TransportadorasHttpService } from '../../../../services/logistics/transportadoras-http.service';
import { Indicador } from '../../../../../types/indicador';
import { TransportadoraDetalhe, TransportadoraInsights } from '../../../../../types/transportadoras';
import { maskCnpj } from '../../../../shared/directives/input-mask.functions';

export interface TransportadoraDetalheData {
  id: string;
}

@Component({
  selector: 'app-transportadora-detalhe',
  standalone: true,
  imports: [CommonModule, RouterLink, MatButtonModule, MatIconModule, MatProgressBarModule, MatDialogModule],
  providers: [DatePipe, DecimalPipe],
  template: `
    <mat-progress-bar *ngIf="loading || gerando" mode="indeterminate"></mat-progress-bar>
    <div class="erro" *ngIf="erro">
      <mat-icon>error_outline</mat-icon><span>{{ erro }}</span>
      <button mat-button type="button" (click)="carregar()">Tentar novamente</button>
    </div>

    <ng-container *ngIf="d as det">
      <div class="cabecalho">
        <div class="titulo">
          <h2 mat-dialog-title>{{ det.cadastrais.razaoSocial }}</h2>
          <div class="sub">
            <span>CNPJ {{ cnpj(det.cadastrais.cnpj) }}</span>
            <span *ngIf="local(det)"> · {{ local(det) }}</span>
          </div>
        </div>
        <div class="chips">
          <span class="chip modal">{{ det.cadastrais.modalPrincipal }}</span>
          <span class="chip status" [class.ativa]="det.cadastrais.status === 'ATIVA'">{{ det.cadastrais.status }}</span>
        </div>
      </div>

      <mat-dialog-content class="corpo">
        <section>
          <h3>Dados cadastrais</h3>
          <dl class="grade">
            <div><dt>Razão social</dt><dd>{{ det.cadastrais.razaoSocial }}</dd></div>
            <div><dt>Nome fantasia</dt><dd>{{ det.cadastrais.nomeFantasia || '—' }}</dd></div>
            <div><dt>CNPJ</dt><dd>{{ cnpj(det.cadastrais.cnpj) }}</dd></div>
            <div><dt>País</dt><dd>{{ det.cadastrais.country || '—' }}</dd></div>
            <div><dt>Endereço</dt><dd>{{ det.cadastrais.address || '—' }}</dd></div>
            <div><dt>Contato comercial</dt><dd>{{ det.cadastrais.commercialContact || '—' }}</dd></div>
            <div><dt>Telefone</dt><dd>{{ det.cadastrais.phone || '—' }}</dd></div>
            <div><dt>E-mail</dt><dd>{{ det.cadastrais.email || '—' }}</dd></div>
            <div><dt>Website</dt><dd>{{ det.cadastrais.website || '—' }}</dd></div>
          </dl>
        </section>

        <section>
          <h3>Serviços e cobertura</h3>
          <dl class="grade">
            <div><dt>Modais</dt><dd>{{ lista(det.servicosCobertura.modaisOperados) }}</dd></div>
            <div><dt>Portos</dt><dd>{{ lista(det.servicosCobertura.portos) }}</dd></div>
            <div><dt>Países</dt><dd>{{ lista(det.servicosCobertura.paises) }}</dd></div>
          </dl>
          <h4>Rotas frequentes</h4>
          <p class="vazio" *ngIf="det.servicosCobertura.rotasFrequentes.length === 0">Sem rotas registradas.</p>
          <table class="tabela" *ngIf="det.servicosCobertura.rotasFrequentes.length > 0">
            <thead><tr><th>Rota</th><th>Embarques</th><th>Tempo médio</th><th>Custo médio</th></tr></thead>
            <tbody>
              <tr *ngFor="let r of det.servicosCobertura.rotasFrequentes">
                <td>{{ r.origin }} → {{ r.destination }}</td>
                <td>{{ r.shipmentCount }}</td>
                <td [title]="r.avgTimeDays.motivo || ''">{{ ind(r.avgTimeDays, ' dias', '1.0-1') }}</td>
                <td [title]="r.avgFreightCost.motivo || ''">{{ ind(r.avgFreightCost, '', '1.2-2', 'R$ ') }}</td>
              </tr>
            </tbody>
          </table>
        </section>

        <section>
          <h3>Desempenho</h3>
          <div class="metricas">
            <div class="metrica" *ngFor="let m of metricas(det)">
              <span class="rotulo">{{ m.rotulo }}</span>
              <strong [class.sem]="m.ind.semDados">{{ ind(m.ind, m.sufixo, m.fmt, m.prefixo) }}</strong>
              <small *ngIf="m.ind.semDados && m.ind.motivo">{{ m.ind.motivo }}</small>
            </div>
            <div class="metrica">
              <span class="rotulo">Total de entregas</span>
              <strong>{{ det.desempenho.totalDeliveries }}</strong>
            </div>
          </div>
        </section>

        <section>
          <h3>Embarques ligados</h3>
          <p class="vazio" *ngIf="det.embarquesLigados.length === 0">Nenhum embarque ligado a esta transportadora.</p>
          <ng-container *ngIf="det.embarquesLigados.length > 0">
            <p class="nota" *ngIf="det.totalEmbarquesLigados > det.embarquesLigados.length">
              Exibindo os {{ det.embarquesLigados.length }} mais recentes de {{ det.totalEmbarquesLigados }}.
            </p>
            <div class="rolagem">
              <table class="tabela">
                <thead>
                  <tr><th>Embarque</th><th>Rota</th><th>ETD</th><th>ETA</th><th>ATA</th><th>Status</th><th>Tracking</th></tr>
                </thead>
                <tbody>
                  <tr *ngFor="let e of det.embarquesLigados">
                    <td><a [routerLink]="['/logistica/embarque', e.id]" (click)="fechar()">{{ e.shipmentNumber }}</a></td>
                    <td>{{ e.portOriginName || '—' }} → {{ e.portDestinationName || '—' }}</td>
                    <td>{{ data(e.etd) }}</td>
                    <td>{{ data(e.eta) }}</td>
                    <td>{{ data(e.ata) }}</td>
                    <td>{{ e.shipmentStatus }}</td>
                    <td>{{ e.trackingStatus }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          </ng-container>
        </section>

        <section>
          <h3>IA &amp; Insights</h3>
          <ng-container *ngIf="insights as ins">
            <div class="metrica inline">
              <span class="rotulo">Score</span>
              <strong [class.sem]="ins.score.semDados">{{ ind(ins.score, '', '1.0-1') }}</strong>
              <small *ngIf="ins.score.semDados && ins.score.motivo">{{ ins.score.motivo }}</small>
            </div>
            <h4>Alertas (calculados)</h4>
            <p class="vazio" *ngIf="ins.alerts.length === 0">Nenhum alerta.</p>
            <ul class="alertas">
              <li *ngFor="let a of ins.alerts" [attr.data-sev]="a.severity">
                <span class="sev">{{ a.severity }}</span> {{ a.message }}
              </li>
            </ul>

            <h4>Resumo</h4>
            <div class="ia" *ngIf="ins.ia?.executiveSummary as resumo">
              <span class="selo">Gerado por IA</span>
              <p>{{ resumo }}</p>
              <ul *ngIf="(ins.ia?.suggestions?.length ?? 0) > 0">
                <li *ngFor="let s of ins.ia?.suggestions"><strong>{{ s.action }}</strong> — {{ s.reason }}</li>
              </ul>
              <small *ngIf="ins.ia?.generatedAt">Gerado em {{ data(ins.ia?.generatedAt) }}</small>
            </div>
            <p class="vazio" *ngIf="ins.ia?.unavailableReason as motivo">IA indisponível: {{ motivo }}</p>
            <p class="vazio" *ngIf="!ins.ia?.executiveSummary && !ins.ia?.unavailableReason">Nenhum resumo gerado ainda.</p>
            <p class="erro-ia" *ngIf="erroIa">{{ erroIa }}</p>
            <button mat-stroked-button type="button" (click)="gerar()" [disabled]="gerando">
              <mat-icon>auto_awesome</mat-icon>
              {{ ins.ia?.executiveSummary ? 'Gerar novamente' : 'Gerar resumo com IA' }}
            </button>
          </ng-container>
        </section>
      </mat-dialog-content>
    </ng-container>

    <mat-dialog-actions align="end">
      <button mat-button type="button" (click)="fechar()">Fechar</button>
    </mat-dialog-actions>
  `,
  styles: [`
    :host { display: block; }
    .cabecalho { display: flex; justify-content: space-between; gap: 16px; flex-wrap: wrap; padding: 8px 24px 0; }
    .cabecalho h2 { padding: 0; margin: 0; }
    .sub { color: #5f6b7a; font-size: 13px; }
    .chips { display: flex; gap: 8px; align-items: center; }
    .chip { padding: 2px 10px; border-radius: 12px; font-size: 12px; background: #e8eef7; color: #26405f; }
    .chip.status.ativa { background: #e0f4e5; color: #1b6b32; }
    .corpo { min-width: min(900px, 90vw); max-height: 70vh; }
    section { margin-bottom: 20px; }
    h3 { margin: 12px 0 8px; font-size: 16px; border-bottom: 1px solid #e3e8ef; padding-bottom: 4px; }
    h4 { margin: 12px 0 6px; font-size: 14px; }
    .grade { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 8px 16px; margin: 0; }
    dt { font-size: 12px; color: #5f6b7a; }
    dd { margin: 0; word-break: break-word; }
    .metricas { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 12px; }
    .metrica { display: flex; flex-direction: column; background: #f6f8fb; padding: 10px; border-radius: 8px; }
    .metrica.inline { display: inline-flex; min-width: 160px; }
    .metrica .rotulo { font-size: 12px; color: #5f6b7a; }
    .metrica strong { font-size: 18px; }
    .metrica strong.sem { color: #8a94a3; font-size: 15px; }
    .metrica small { color: #8a94a3; }
    .tabela { width: 100%; border-collapse: collapse; font-size: 13px; }
    .tabela th, .tabela td { text-align: left; padding: 6px 8px; border-bottom: 1px solid #e3e8ef; }
    .rolagem { overflow-x: auto; }
    .vazio, .nota { color: #5f6b7a; font-size: 13px; }
    .alertas { padding-left: 18px; }
    .sev { font-weight: 600; font-size: 11px; margin-right: 6px; }
    .ia { background: #f4f0ff; border-radius: 8px; padding: 10px 12px; margin-bottom: 8px; }
    .selo { display: inline-block; font-size: 11px; background: #6c4fd1; color: #fff; padding: 1px 8px; border-radius: 10px; }
    .erro, .erro-ia { display: flex; gap: 8px; align-items: center; color: #b3261e; padding: 8px 24px; }
  `]
})
export class TransportadoraDetalheComponent implements OnInit {
  private readonly svc = inject(TransportadorasHttpService);
  private readonly dialogRef = inject<MatDialogRef<TransportadoraDetalheComponent>>(MatDialogRef, { optional: true });
  private readonly dados = inject<TransportadoraDetalheData>(MAT_DIALOG_DATA);
  private readonly decimal = inject(DecimalPipe);
  private readonly datePipe = inject(DatePipe);

  d: TransportadoraDetalhe | null = null;
  insights: TransportadoraInsights | null = null;
  loading = false;
  gerando = false;
  erro = '';
  erroIa = '';

  ngOnInit(): void {
    this.carregar();
  }

  carregar(): void {
    this.loading = true;
    this.erro = '';
    this.svc.detalhe(this.dados.id).subscribe({
      next: (r) => {
        this.d = r;
        this.insights = r.iaInsights;
        this.loading = false;
      },
      error: (e: Error) => {
        this.erro = e.message;
        this.loading = false;
      }
    });
  }

  gerar(): void {
    this.gerando = true;
    this.erroIa = '';
    this.svc.gerarInsights(this.dados.id).subscribe({
      next: (r) => {
        this.insights = r;
        this.gerando = false;
      },
      error: (e: Error) => {
        this.erroIa = e.message;
        this.gerando = false;
      }
    });
  }

  fechar(): void {
    this.dialogRef?.close();
  }

  cnpj(v: string | null | undefined): string {
    return maskCnpj((v ?? '').replace(/\D/g, ''));
  }

  local(det: TransportadoraDetalhe): string {
    const c = det.cadastrais;
    return [c.city, c.state].filter((x) => !!x).join('/');
  }

  lista(v: string[] | null | undefined): string {
    return v && v.length > 0 ? v.join(', ') : '—';
  }

  data(v: string | null | undefined): string {
    return v ? (this.datePipe.transform(v, 'dd/MM/yyyy') ?? '—') : '—';
  }

  /** Indicador: valor formatado ou "Sem dados" (nunca valor estimado). */
  ind(i: Indicador<number> | null | undefined, sufixo = '', fmt = '1.0-2', prefixo = ''): string {
    if (!i || i.semDados || i.valor === null || i.valor === undefined) return 'Sem dados';
    return `${prefixo}${this.decimal.transform(i.valor, fmt, 'pt-BR') ?? ''}${sufixo}`;
  }

  metricas(det: TransportadoraDetalhe) {
    const p = det.desempenho;
    return [
      { rotulo: 'Score', ind: p.score, sufixo: '', fmt: '1.0-1', prefixo: '' },
      { rotulo: 'Pontualidade', ind: p.punctuality, sufixo: '%', fmt: '1.0-1', prefixo: '' },
      { rotulo: 'SLA', ind: p.sla, sufixo: '%', fmt: '1.0-1', prefixo: '' },
      { rotulo: 'Tempo médio de entrega', ind: p.avgDeliveryTimeDays, sufixo: ' dias', fmt: '1.0-1', prefixo: '' },
      { rotulo: 'Custo por tonelada', ind: p.costPerTon, sufixo: '', fmt: '1.2-2', prefixo: 'R$ ' }
    ];
  }
}
