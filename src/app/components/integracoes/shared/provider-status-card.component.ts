import { Component, EventEmitter, Input, Output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatTooltipModule } from '@angular/material/tooltip';
import { IntegrationStatusItem } from '../../../services/integracoes/integracoes.types';
import {
  authMethodLabel,
  buildLayerViews,
  environmentLabel,
  relativeTime,
  statusVisual
} from '../../../services/integracoes/integracoes-utils';

/** Cartão de status de um provedor (Siscomex, MAPA ou Banco Central). */
@Component({
  selector: 'app-provider-status-card',
  standalone: true,
  imports: [CommonModule, MatCardModule, MatButtonModule, MatIconModule, MatProgressSpinnerModule, MatTooltipModule],
  templateUrl: './provider-status-card.component.html',
  styleUrls: ['./provider-status-card.component.scss']
})
export class ProviderStatusCardComponent {
  @Input({ required: true }) item!: IntegrationStatusItem;
  @Input() testing = false;
  @Output() test = new EventEmitter<void>();

  get visual() {
    return statusVisual(this.item.status);
  }
  get layers() {
    return buildLayerViews(this.item.layers);
  }
  get env() {
    return environmentLabel(this.item.environment);
  }
  get auth() {
    return authMethodLabel(this.item);
  }
  get relative() {
    return relativeTime(this.item.lastTestAt);
  }
  get dependsOnSiscomex(): boolean {
    return this.item.provider === 'MAPA' || !!this.item.dependsOn;
  }
}
