import { Observable } from 'rxjs';
import { AuthChallenge, AuthOrganization, MfaMethod } from '../../../types/auth-flow';

// Implementação real sobre o BFF; erros do backend sobem para a tela (sem mock).
export interface IAuthFlowService {
  // Flow-continuity state read by /mfa and /select-company after navigation.
  lastCpf: string | null;
  lastChallenge: AuthChallenge | null;
  readonly defaultOrganizations: AuthOrganization[];

  setLastCpf(cpf: string): void;
  setLastChallenge(challenge: AuthChallenge): void;
  reset(): void;

  // Flow steps.
  identify(cpf: string): Observable<AuthChallenge>;
  verifyPassword(cpf: string, password: string): Observable<AuthChallenge>;
  verifyMfa(code: string, method?: MfaMethod): Observable<AuthChallenge>;
  sendEmailCode(): Observable<AuthChallenge>;
  verifyRecoveryCode(code: string): Observable<AuthChallenge>;
  selectOrganization(orgId: string): Observable<AuthChallenge>;

  // Password recovery.
  requestPasswordReset(identifier: string): Observable<{ message?: string; activationLink?: string }>;
  resetPassword(token: string, newPassword: string): Observable<{ ok?: boolean; message?: string }>;
}
