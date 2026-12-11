import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { MatCardModule } from '@angular/material/card';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { WatchlistHttpService, TARGET_TYPE_LABELS } from '../../../services/intelligence/watchlist-http.service';
import { RefOption } from '../../../services/referencias/referencias.types';
import { RefAutocompleteComponent } from '../../../shared/components/ref-autocomplete/ref-autocomplete.component';
import { InputMaskDirective } from '../../../shared/directives/input-mask.directive';
import {
  WatchlistItem,
  WatchlistSuggestion,
  WatchlistTargetType,
} from '../../../../types/watchlist';

interface TypeOption {
  value: WatchlistTargetType;
  label: string;
}

@Component({
  selector: 'app-watchlist',
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    MatCardModule,
    MatIconModule,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatSlideToggleModule,
    MatTooltipModule,
    MatSnackBarModule,
    RefAutocompleteComponent,
    InputMaskDirective,
  ],
  templateUrl: './watchlist.component.html',
  styleUrls: ['./watchlist.component.scss'],
})
export class WatchlistComponent implements OnInit {
  private service = inject(WatchlistHttpService);
  /** Combos para tipos que já existem no EIP (país, porto, produto). */
  opcoes: Partial<Record<WatchlistTargetType, RefOption[]>> = {};
  private snackBar = inject(MatSnackBar);

  // Stable fields bound in the template (no array-rebuilding getters).
  items: WatchlistItem[] = [];
  suggestions: WatchlistSuggestion[] = [];
  typeOptions: TypeOption[] = [];
  readonly typeLabels = TARGET_TYPE_LABELS;

  isLoading = false;
  newType: WatchlistTargetType = 'COUNTRY';
  newLabel = '';

  ngOnInit(): void {
    this.service.opcoes().subscribe((o) => (this.opcoes = o as Partial<Record<WatchlistTargetType, RefOption[]>>));
    this.typeOptions = (Object.keys(TARGET_TYPE_LABELS) as WatchlistTargetType[]).map(
      (value) => ({ value, label: TARGET_TYPE_LABELS[value] })
    );
    this.loadWatchlist();
  }

  trackById(_index: number, item: WatchlistItem): string {
    return item.id;
  }

  trackSuggestion(_index: number, s: WatchlistSuggestion): string {
    return s.type + '|' + s.label;
  }

  get opcoesTipo(): RefOption[] | null {
    return this.opcoes[this.newType] ?? null;
  }

  private loadWatchlist(): void {
    this.isLoading = true;
    this.service.getWatchlist().subscribe({
      next: (list) => {
        this.items = list;
        this.isLoading = false;
        this.service.getSuggestions(list).subscribe((s) => (this.suggestions = s));
      },
      error: (e: Error) => {
        this.isLoading = false;
        this.snackBar.open(e.message, 'Fechar', { duration: 5000 });
      }
    });
  }

  add(): void {
    const label = (this.newLabel ?? '').trim();
    if (!label) {
      return;
    }
    this.adicionar(this.newType, label, () => (this.newLabel = ''));
  }

  addSuggestion(s: WatchlistSuggestion): void {
    this.adicionar(s.type, s.label);
  }

  private adicionar(type: WatchlistTargetType, label: string, depois?: () => void): void {
    this.service.addItem(type, label).subscribe({
      next: () => {
        depois?.();
        this.snackBar.open('Acompanhamento adicionado. Os alertas passam a considerar este item.', 'Fechar', { duration: 3000 });
        this.loadWatchlist();
      },
      error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
    });
  }

  toggle(item: WatchlistItem): void {
    this.service.toggleItem(item.id).subscribe({
      next: (n) => (this.items = this.items.map((i) => (i.id === n.id ? n : i))),
      error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
    });
  }

  remove(item: WatchlistItem): void {
    this.service.removeItem(item.id).subscribe({
      next: () => {
        this.snackBar.open('Acompanhamento removido.', 'Fechar', { duration: 3000 });
        this.loadWatchlist();
      },
      error: (e: Error) => this.snackBar.open(e.message, 'Fechar', { duration: 5000 })
    });
  }
}