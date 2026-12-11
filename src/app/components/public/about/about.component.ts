import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { PublicHeaderComponent } from '../public-header/public-header.component';
import { PublicFooterComponent } from '../public-footer/public-footer.component';

interface ValueChip {
  id: string;
  label: string;
  icon: string;
}

@Component({
  selector: 'app-about',
  standalone: true,
  imports: [
    CommonModule, RouterModule, MatIconModule,
    PublicHeaderComponent, PublicFooterComponent,
  ],
  templateUrl: './about.component.html',
  styleUrls: ['./about.component.scss'],
})
export class AboutComponent {
  values: ValueChip[] = [
    { id: 'confianca', label: 'Confiança', icon: 'handshake' },
    { id: 'seguranca', label: 'Segurança', icon: 'shield' },
    { id: 'inovacao', label: 'Inovação', icon: 'lightbulb' },
    { id: 'transparencia', label: 'Transparência', icon: 'visibility' },
    { id: 'eficiencia', label: 'Eficiência', icon: 'speed' },
    { id: 'inteligencia', label: 'Inteligência', icon: 'psychology' },
    { id: 'foco-cliente', label: 'Foco no cliente', icon: 'favorite' },
  ];

  trackById(_: number, item: ValueChip): string { return item.id; }
}
