import { Observable } from 'rxjs';
import { DashboardCompleto, FiltrosDashboard, OptionsFilters } from '../../../types/dashboard';

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export interface IDashboardService {
  getDashboardData(filtros?: FiltrosDashboard): Observable<DashboardCompleto>;
  getOptionsFilters(): Observable<OptionsFilters>;
}
