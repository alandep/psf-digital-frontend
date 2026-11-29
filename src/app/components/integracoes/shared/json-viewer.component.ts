import { Component, Input, OnChanges, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Clipboard } from '@angular/cdk/clipboard';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatSnackBar } from '@angular/material/snack-bar';
import { KeyValueRow, prettyJson, toKeyValueRows } from '../../../services/integracoes/integracoes-utils';

/** Exibe o JSON oficial como tabela chave/valor expansível, com botão copiar. */
@Component({
  selector: 'app-json-viewer',
  standalone: true,
  imports: [CommonModule, MatButtonModule, MatIconModule, JsonViewerComponent],
  template: `
    @if (!nested) {
      <div class="jv-toolbar">
        <button mat-stroked-button type="button" (click)="copy()" aria-label="Copiar JSON completo">
          <mat-icon>content_copy</mat-icon> Copiar JSON
        </button>
      </div>
    }
    @if (rows.length === 0) {
      <p class="jv-empty">Resposta sem conteúdo.</p>
    } @else {
      <table class="jv-table" [class.jv-nested]="nested">
        <tbody>
          @for (row of rows; track row.key) {
            <tr>
              <th scope="row">{{ row.key }}</th>
              <td>
                @if (row.expandable) {
                  <button mat-button type="button" class="jv-toggle" (click)="toggle(row.key)"
                          [attr.aria-expanded]="isOpen(row.key)"
                          [attr.aria-label]="(isOpen(row.key) ? 'Recolher ' : 'Expandir ') + row.key">
                    <mat-icon>{{ isOpen(row.key) ? 'expand_less' : 'expand_more' }}</mat-icon>
                    {{ row.preview }}
                  </button>
                  @if (isOpen(row.key)) {
                    <app-json-viewer [data]="row.value" [nested]="true"></app-json-viewer>
                  }
                } @else {
                  <span class="jv-value">{{ row.preview }}</span>
                }
              </td>
            </tr>
          }
        </tbody>
      </table>
    }
  `,
  styles: [`
    .jv-toolbar { display: flex; justify-content: flex-end; margin-bottom: 8px; }
    .jv-empty { color: #666; margin: 0; }
    .jv-table { width: 100%; border-collapse: collapse; font-size: 0.9rem; }
    .jv-table th, .jv-table td { text-align: left; vertical-align: top; padding: 6px 10px; border-bottom: 1px solid #e0e0e0; }
    .jv-table th { width: 30%; font-weight: 600; color: #37474f; word-break: break-word; }
    .jv-value { word-break: break-word; }
    .jv-nested { margin-top: 6px; background: #fafafa; }
    .jv-toggle { padding: 0 8px; min-width: 0; }
  `]
})
export class JsonViewerComponent implements OnChanges {
  @Input() data: unknown;
  @Input() nested = false;

  private readonly clipboard = inject(Clipboard);
  private readonly snackBar = inject(MatSnackBar);

  rows: KeyValueRow[] = [];
  private open = new Set<string>();

  ngOnChanges(): void {
    this.rows = toKeyValueRows(this.data);
    this.open.clear();
  }

  isOpen(key: string): boolean {
    return this.open.has(key);
  }

  toggle(key: string): void {
    if (!this.open.delete(key)) {
      this.open.add(key);
    }
  }

  copy(): void {
    const ok = this.clipboard.copy(prettyJson(this.data));
    this.snackBar.open(ok ? 'JSON copiado.' : 'Não foi possível copiar o JSON.', 'OK', { duration: 3000 });
  }
}
