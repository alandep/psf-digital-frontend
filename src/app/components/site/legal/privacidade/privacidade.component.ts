import { AfterViewInit, ChangeDetectorRef, Component, ElementRef, ViewChild, inject } from '@angular/core';
import { CommonModule, Location } from '@angular/common';
import { RouterModule } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { LEGAL_DOCUMENTS } from '../legal-documents';
import { LegalDocument } from '../../../../../types/saas-billing';
import { PublicHeaderComponent } from '../../../public/public-header/public-header.component';
import { PublicFooterComponent } from '../../../public/public-footer/public-footer.component';

@Component({
  selector: 'app-privacidade',
  standalone: true,
  imports: [CommonModule, RouterModule, MatIconModule, PublicHeaderComponent, PublicFooterComponent],
  templateUrl: './privacidade.component.html',
  styleUrls: ['./privacidade.component.scss'],
})
export class PrivacidadeComponent implements AfterViewInit {
  private location = inject(Location);
  private cdr = inject(ChangeDetectorRef);
  @ViewChild('corpo') private corpo?: ElementRef<HTMLElement>;

  doc: LegalDocument = LEGAL_DOCUMENTS
    .find((d) => d.type === 'PRIVACY')!;

  /** Índice lateral montado dos títulos (h2) do documento. */
  indice: { id: string; titulo: string }[] = [];
  minutosLeitura = 5;

  ngAfterViewInit(): void {
    const el = this.corpo?.nativeElement;
    if (!el) return;
    this.indice = Array.from(el.querySelectorAll('h2')).map((h, i) => {
      const id = 'secao-' + (i + 1);
      h.id = id;
      return { id, titulo: (h.textContent ?? '').trim() };
    });
    const palavras = (el.textContent ?? '').trim().split(/\s+/).length;
    this.minutosLeitura = Math.max(1, Math.round(palavras / 200));
    this.cdr.detectChanges();
  }

  irPara(ev: Event, id: string): void {
    ev.preventDefault();
    document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }

  voltar(): void {
    this.location.back();
  }
}
