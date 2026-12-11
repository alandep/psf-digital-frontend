import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError, map } from 'rxjs';
import { environment } from '../../../environments/environment';
import { tratarErro } from '../http-erro';
import { AccessProfile, PermissionAction, ProfileMetrics, ProfilePermission } from '../../../types/perfil-acesso';

interface PerfilResumoDto {
  id: string; role: string; name: string; description: string | null; color: string; system: boolean; usersCount: number;
  telasLiberadas: number; permissions: { screenId: string; actions: PermissionAction[] }[]; version: number | null;
}
interface PainelDto {
  perfis: PerfilResumoDto[];
  metricas: { totalPerfis: number; perfisSistema: number; perfisCustom: number; totalTelas: number; totalPermissoes: number };
}

/** Perfil do painel com o papel atribuível à membership (sistema ou PERFIL:<id>). */
export interface PerfilPainel extends AccessProfile { role: string; telasLiberadas: number; }
export interface OpcaoPerfil { valor: string; nome: string; sistema: boolean; }

/** Cliente real de /bff/admin/perfis-acesso. Sem mock. */
@Injectable({ providedIn: 'root' })
export class PerfisAcessoHttpService {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.bffBaseUrl}/bff/admin/perfis-acesso`;
  private readonly erro = tratarErro('Perfis de Acesso', 'Perfil não encontrado.');

  painel(): Observable<{ perfis: PerfilPainel[]; metricas: ProfileMetrics }> {
    return this.http.get<PainelDto>(`${this.api}/painel`).pipe(
      map((d) => ({
        perfis: d.perfis.map((p) => ({
          id: p.id, role: p.role, name: p.name, description: p.description ?? '', color: p.color, system: p.system,
          usersCount: p.usersCount, telasLiberadas: p.telasLiberadas, createdAt: new Date(), updatedAt: new Date(),
          // Backend usa a rota ('dashboards/principal'); o diálogo usa o screenId do catálogo ('dashboards_principal').
          permissions: p.permissions.map((x) => ({ screenId: x.screenId.replace(/\//g, '_'), actions: [...x.actions] }))
        })),
        metricas: d.metricas
      })),
      catchError(this.erro));
  }

  opcoes(): Observable<OpcaoPerfil[]> {
    return this.http.get<OpcaoPerfil[]>(`${this.api}/opcoes`).pipe(catchError(this.erro));
  }

  criar(p: AccessProfile): Observable<unknown> {
    return this.http.post(this.api, this.corpo(p)).pipe(catchError(this.erro));
  }

  atualizar(id: string, p: AccessProfile): Observable<unknown> {
    return this.http.put(`${this.api}/${id}`, this.corpo(p)).pipe(catchError(this.erro));
  }

  excluir(id: string): Observable<void> {
    return this.http.delete<void>(`${this.api}/${id}`).pipe(catchError(this.erro));
  }

  private corpo(p: AccessProfile): Record<string, unknown> {
    const perms: ProfilePermission[] = p.permissions.filter((x) => x.actions.length > 0)
      .map((x) => ({ screenId: x.screenId.replace(/_/g, '/'), actions: x.actions }));
    return { name: p.name, description: p.description, color: p.color, permissions: JSON.stringify(perms) };
  }
}
