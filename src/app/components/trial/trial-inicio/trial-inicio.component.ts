import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';

import { MatCardModule } from '@angular/material/card';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatChipsModule } from '@angular/material/chips';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';

import { forkJoin } from 'rxjs';
import { ONBOARDING_SERVICE } from '../../../services/onboarding/onboarding-service.token';
import {
  TrialDashboard,
  TrialSetupStep,
  DiscoveryShortcut,
} from '../../../../types/trial-dashboard';

@Component({
  selector: 'app-trial-inicio',
  standalone: true,
  imports: [
    CommonModule, RouterModule, MatCardModule, MatButtonModule, MatIconModule,
    MatChipsModule, MatProgressBarModule, MatSnackBarModule,
  ],
  templateUrl: './trial-inicio.component.html',
  styleUrls: ['./trial-inicio.component.scss'],
})
export class TrialInicioComponent implements OnInit {
  private onboarding = inject(ONBOARDING_SERVICE);
  private snackBar = inject(MatSnackBar);
  dashboard: TrialDashboard | null = null;
  /** Atalhos para as áreas principais do EIP (rotas reais do menu). */
  readonly shortcuts: DiscoveryShortcut[] = [
    { icon: 'auto_awesome', label: 'AI Hub', route: 'ai-hub' },
    { icon: 'flight_takeoff', label: 'Exportações', route: 'exportacoes/gerenciar' },
    { icon: 'description', label: 'DU-E', route: 'documentos/due' },
    { icon: 'verified_user', label: 'Licenças', route: 'compliance/licencas' },
    { icon: 'local_shipping', label: 'Logística', route: 'logistica/embarque' },
  ];
  isLoading = false;
  ngOnInit(): void {
    this.load();
  }
  /** Avaliação e checklist reais do Tenant (GET /bff/onboarding/trial e /status). */
  load(): void {
    this.isLoading = true;
    forkJoin({ trial: this.onboarding.getTrialState(), progresso: this.onboarding.getOnboardingProgress() }).subscribe({
      next: ({ trial, progresso }) => {
        const steps = (progresso.steps ?? []).map((s) => ({ key: s.key, label: s.label, done: s.done }));
        this.dashboard = {
          planName: trial.planName,
          daysRemaining: trial.daysRemaining,
          setupPercent: progresso.percent,
          steps,
          hasData: steps.some((s) => s.done && /export/i.test(s.key)),
          sampleDataLoaded: false,
        };
        this.isLoading = false;
      },
      error: (e: { message?: string }) => {
        this.isLoading = false;
        this.snackBar.open(e?.message || 'Não foi possível carregar sua avaliação.', 'Fechar', { duration: 5000 });
      },
    });
  }
  trackByStepKey(_index: number, step: TrialSetupStep): string {
    return step.key;
  }
  trackByShortcutLabel(_index: number, shortcut: DiscoveryShortcut): string {
    return shortcut.label;
  }
}