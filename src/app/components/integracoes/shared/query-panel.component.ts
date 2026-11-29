import { Component, Input, OnDestroy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Observable, Subscription } from 'rxjs';
import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { SiscomexQueryResponse } from '../../../services/integracoes/integracoes.types';
import { environmentLabel } from '../../../services/integracoes/integracoes-utils';
import { apiErrorMessage } from '../../../services/finance/finance-utils';
import { JsonViewerComponent } from './json-viewer.component';

/** Painel genérico de consulta por identificador (DU-E, LPCO, modelo de LPCO). */
@Component({
  selector: 'app-query-panel',
  standalone: true,
  imports: [
    CommonModule, FormsModule, MatCardModule, MatButtonModule, MatIconModule,
    MatFormFieldModule, MatInputModule, MatProgressSpinnerModule, JsonViewerComponent
  ],
  template: `
    <mat-card class="qp-card">
      <mat-card-header>
        <mat-icon mat-card-avatar>{{ icon }}</mat-icon>
        <mat-card-title>{{ title }}</mat-card-title>
        @if (subtitle) { <mat-card-subtitle>{{ subtitle }}</mat-card-subtitle> }
      </mat-card-header>
      <mat-card-content>
        <form class="qp-form" (ngSubmit)="run()">
          <mat-form-field appearance="outline" class="qp-field">
            <mat-label>{{ label }}</mat-label>
            <input matInput name="value" [(ngModel)]="value" [placeholder]="placeholder" autocomplete="off" />
          </mat-form-field>
          <button mat-flat-button color="primary" type="submit" [disabled]="loading || !value.trim()">
            @if (loading) { <mat-spinner diameter="18"></mat-spinner> } @else { <mat-icon>search</mat-icon> }
            Consultar
          </button>
        </form>

        @if (error) {
          <div class="qp-error" role="alert"><mat-icon>error_outline</mat-icon> {{ error }}</div>
        }
        @if (result) {
          <div class="qp-meta">
            <span><strong>Origem:</strong> {{ result.source }}</span>
            <span><strong>Ambiente:</strong> {{ env(result.environment) }}</span>
            @if (result.consultedAt) { <span><strong>Consultado em:</strong> {{ result.consultedAt | date:'dd/MM/yyyy HH:mm:ss' }}</span> }
            @if (result.httpStatus) { <span><strong>HTTP:</strong> {{ result.httpStatus }}</span> }
          </div>
          <app-json-viewer [data]="result.data"></app-json-viewer>
        }
      </mat-card-content>
    </mat-card>
  `,
  styles: [`
    .qp-card { margin-bottom: 16px; }
    .qp-form { display: flex; gap: 12px; align-items: flex-start; flex-wrap: wrap; margin-top: 12px; }
    .qp-field { flex: 1 1 260px; }
    .qp-form button { height: 56px; }
    .qp-error { display: flex; gap: 8px; align-items: center; color: #b71c1c; background: #ffebee; padding: 10px 12px; border-radius: 6px; }
    .qp-meta { display: flex; flex-wrap: wrap; gap: 4px 20px; font-size: 0.85rem; color: #455a64; margin-bottom: 8px; }
  `]
})
export class QueryPanelComponent implements OnDestroy {
  @Input() title = '';
  @Input() subtitle = '';
  @Input() icon = 'search';
  @Input() label = 'Número';
  @Input() placeholder = '';
  @Input({ required: true }) query!: (value: string) => Observable<SiscomexQueryResponse>;

  value = '';
  loading = false;
  error = '';
  result: SiscomexQueryResponse | null = null;
  private sub?: Subscription;

  env = environmentLabel;

  run(): void {
    const v = this.value.trim();
    if (!v || this.loading) {
      return;
    }
    this.loading = true;
    this.error = '';
    this.result = null;
    this.sub = this.query(v).subscribe({
      next: (res) => {
        this.result = res;
        this.loading = false;
      },
      error: (err) => {
        this.error = apiErrorMessage(err, 'Não foi possível concluir a consulta.');
        this.loading = false;
      }
    });
  }

  ngOnDestroy(): void {
    this.sub?.unsubscribe();
  }
}
