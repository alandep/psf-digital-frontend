// Flags legadas: todos os serviços já usam o BFF real (não há mais mocks).
// Só realApis.auth ainda é lido (AuthProfileService/MFA) e deve ficar true.
export interface RealApiFlags {
  auth: boolean;
  export: boolean;
  subscription: boolean;
  documents: boolean;
  finance: boolean;
  crm: boolean;
  ai: boolean;
  compliance: boolean;
  dashboard: boolean;
}

export interface Environment {
  production: boolean;
  useMockServices: boolean;
  // Empty in dev too: requests use relative '/bff/...' paths and the Angular
  // dev-server proxy (proxy.conf.json) forwards them to the backend
  // same-origin, so no CORS and the session cookie flows.
  bffBaseUrl: string;
  realApis: RealApiFlags;
}

export const environment: Environment = {
  production: false,
  useMockServices: false,
  bffBaseUrl: '',
  realApis: {
    // AI Hub now calls the real BFF (needs authenticated session + CSRF cookie), so identity must use the backend too for the E2E UI test
    auth: true,
    export: true,
    subscription: true,
    documents: true,
    finance: true,
    crm: true,
    // Enabled for cloud-profile integration testing
    ai: true,
    // Tela de Certificações usa o backend real de compliance (BFF)
    compliance: true,
    // Roteia o Dashboard Principal ao BFF real
    dashboard: true
  }
};
