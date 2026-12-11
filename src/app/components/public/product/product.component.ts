import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { PublicHeaderComponent } from '../public-header/public-header.component';
import { PublicFooterComponent } from '../public-footer/public-footer.component';

interface Capability {
  id: string;
  icon: string;
  title: string;
  description: string;
  /** Telas reais do EIP que entregam a capacidade. */
  destaques: string[];
}

@Component({
  selector: 'app-product',
  standalone: true,
  imports: [CommonModule, RouterModule, MatIconModule, PublicHeaderComponent, PublicFooterComponent],
  templateUrl: './product.component.html',
  styleUrls: ['./product.component.scss'],
})
export class ProductComponent {
  capabilities: Capability[] = [
    {
      id: 'operacoes', icon: 'inventory_2', title: 'Operações de Exportação',
      description: 'Do contrato ao embarque, centralize o acompanhamento das operações.',
      destaques: ['Pendências e conformidade calculadas', 'Contratos e modelos', 'Lotes e rastreabilidade'],
    },
    {
      id: 'ai-hub', icon: 'smart_toy', title: 'AI Hub',
      description: 'IA integrada para auxiliar análise, documentos, classificação, tradução e tomada de decisão.',
      destaques: ['Preenchimento por OCR', 'Classificação NCM', 'Assistente do EIP'],
    },
    {
      id: 'documentos', icon: 'description', title: 'Documentos',
      description: 'Centralização e gestão dos documentos relacionados à operação.',
      destaques: ['DU-E, Invoice e Packing List', 'Bill of Lading', 'Certificados com validade'],
    },
    {
      id: 'logistica', icon: 'local_shipping', title: 'Logística',
      description: 'Acompanhe embarques, portos, transportadoras e etapas logísticas.',
      destaques: ['Embarques e containers', 'Portos e navios', 'Simulação de rotas com IA'],
    },
    {
      id: 'financeiro', icon: 'account_balance', title: 'Financeiro',
      description: 'Centralize informações financeiras relacionadas às operações.',
      destaques: ['Câmbio com PTAX', 'Trade finance e hedge', 'Simulador de rentabilidade'],
    },
    {
      id: 'compliance', icon: 'verified_user', title: 'Compliance',
      description: 'Apoie controles, verificações e processos de conformidade da operação internacional.',
      destaques: ['Licenças e regulamentações', 'Due diligence (KYC/AML)', 'Verificação de sanções'],
    },
  ];

  readonly fluxo = [
    { icon: 'gavel', label: 'Contrato' },
    { icon: 'flight_takeoff', label: 'Exportação' },
    { icon: 'description', label: 'Documentos' },
    { icon: 'directions_boat', label: 'Embarque' },
    { icon: 'payments', label: 'Recebimento' },
  ];

  trackById(_: number, item: Capability): string { return item.id; }
}
