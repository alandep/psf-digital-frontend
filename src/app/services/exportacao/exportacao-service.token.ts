import { InjectionToken, Provider } from '@angular/core';
import { IExportacaoService } from './exportacao-service.interface';
import { ExportacaoRealService } from './exportacao-real.service';

export const EXPORTACAO_SERVICE = new InjectionToken<IExportacaoService>('ExportacaoService');

/** Exportações sempre no backend real (BFF /bff/exportacoes). */
export const exportacaoServiceProvider: Provider = {
  provide: EXPORTACAO_SERVICE,
  useClass: ExportacaoRealService
};
