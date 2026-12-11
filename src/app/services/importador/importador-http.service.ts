import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { IImportadorService } from './importador-service.interface';
import { environment } from '../../../environments/environment';
import { Importador, NovoImportador } from '../../../types/importador';

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
@Injectable({
  providedIn: 'root'
})
export class ImportadorHttpService implements IImportadorService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/importadores`;

  listar(): Observable<Importador[]> {
    return this.http.get<Importador[]>(this.api);
  }

  criar(payload: NovoImportador): Observable<Importador> {
    return this.http.post<Importador>(this.api, payload);
  }
}
