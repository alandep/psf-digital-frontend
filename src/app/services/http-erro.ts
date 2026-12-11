import { HttpParams } from '@angular/common/http';
import { Observable, throwError } from 'rxjs';

/** Erro de API normalizado: mensagem pt-BR, status HTTP e erros por campo ({field, message}). */
export type ErroApi = Error & { status?: number; errors?: { field?: string; message?: string }[] };

/** Mensagem amigável por status; 422 usa a mensagem do servidor. */
export function mensagemErro(err: unknown, area: string, naoEncontrado = 'Registro não encontrado.'): string {
  const e = err as Partial<ErroApi> & { error?: { message?: string } } | null;
  switch (e?.status) {
    case 0: return 'Sem conexão com o servidor. Verifique sua rede e tente novamente.';
    case 403: return `Você não tem permissão para esta ação em ${area}.`;
    case 404: return naoEncontrado;
    case 409: return e?.error?.message || e?.message || 'O registro foi alterado por outro usuário. Recarregue e tente de novo.';
    default: return e?.error?.message || e?.message || 'Ocorreu um erro inesperado.';
  }
}

/** Fábrica do operador catchError das classes de serviço HTTP. */
export function tratarErro(area: string, naoEncontrado?: string): (e: unknown) => Observable<never> {
  return (e: unknown) => {
    const x = e as { status?: number; errors?: unknown; error?: { errors?: unknown } };
    const errors = Array.isArray(x?.errors) ? x.errors : Array.isArray(x?.error?.errors) ? x.error!.errors : undefined;
    return throwError(() => Object.assign(new Error(mensagemErro(e, area, naoEncontrado)), { status: x?.status, errors }));
  };
}

/** Query params sem valores vazios. */
export function params(o: Record<string, string | number | boolean | null | undefined>): HttpParams {
  let p = new HttpParams();
  for (const [k, v] of Object.entries(o)) if (v !== null && v !== undefined && String(v).trim() !== '') p = p.set(k, String(v).trim());
  return p;
}

/** Aplica os erros por campo (422) aos controles do formulário e devolve as linhas "Rótulo: mensagem". */
export function aplicarErrosCampos(
  form: { get(path: string): { setErrors(e: Record<string, unknown> | null): void; markAsTouched(): void } | null },
  err: unknown, rotulos: Record<string, string>,
): string[] {
  const l = (err as ErroApi)?.errors ?? [];
  for (const it of l) {
    const c = it.field ? form.get(it.field) : null;
    if (c) { c.setErrors({ servidor: it.message }); c.markAsTouched(); }
  }
  return l.map((i) => `${rotulos[i.field ?? ''] ?? i.field}: ${i.message}`);
}
