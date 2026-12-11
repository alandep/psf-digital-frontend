import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatTableModule } from '@angular/material/table';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { SaasLeadsHttpService, rotuloCanal } from '../../../services/super-admin/saas-leads-http.service';

interface Linha { key: string; channel: string; leads: number; trials: number; customers: number; conversionPercent: number; trialConversion: number; }
interface Barra { key: string; channel: string; conversionPercent: number; percentWidth: number; }

/** Conversão por Canal calculada dos leads reais (origem utm ou canal de entrada) + análise Gemini. Sem mock. */
@Component({
  selector: 'app-conversao',
  standalone: true,
  imports: [CommonModule, FormsModule, MatCardModule, MatIconModule, MatButtonModule, MatTableModule, MatFormFieldModule, MatSelectModule,
    MatTooltipModule, MatProgressBarModule],
  templateUrl: './conversao.component.html',
  styleUrls: ['./conversao.component.scss'],
})
export class ConversaoComponent implements OnInit {
  private http = inject(SaasLeadsHttpService);

  isLoading = false;
  erro: string | null = null;
  dias = 90;
  agrupamento = 'origem';
  kpis: { totalLeads: number; totalTrials: number; totalCustomers: number; avgConversion: number } | null = null;
  channels: Linha[] = [];
  bars: Barra[] = [];
  analise: string | null = null;
  origemAnalise: string | null = null;
  displayedColumns = ['channel', 'leads', 'trials', 'customers', 'conversionPercent'];

  ngOnInit(): void { this.load(); }

  load(): void {
    this.isLoading = true;
    this.erro = null;
    this.http.conversao(this.dias, this.agrupamento).subscribe({
      next: (c) => {
        this.kpis = { totalLeads: c.totalLeads, totalTrials: c.totalTrials, totalCustomers: c.totalClientes, avgConversion: c.conversaoMedia };
        this.channels = c.canais.map((x) => ({ key: x.chave, channel: this.agrupamento === 'canal' ? rotuloCanal(x.chave) : x.rotulo,
          leads: x.leads, trials: x.trials, customers: x.clientes, conversionPercent: x.conversaoPct, trialConversion: x.conversaoTrialPct }));
        const max = Math.max(...this.channels.map((x) => x.conversionPercent), 1);
        this.bars = this.channels.map((x) => ({ key: x.key, channel: x.channel, conversionPercent: x.conversionPercent,
          percentWidth: Math.round((x.conversionPercent / max) * 100) }));
        this.analise = c.analise;
        this.origemAnalise = c.origemAnalise;
        this.isLoading = false;
      },
      error: (e: Error) => { this.erro = e.message; this.isLoading = false; }
    });
  }

  trackByBar(_: number, b: Barra): string { return b.key; }
}
