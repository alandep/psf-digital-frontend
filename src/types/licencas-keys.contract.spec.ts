/**
 * Contrato de chaves JSON backend x frontend para licencas (requisitos 21.10 e 21.11).
 *
 * O snapshot e gerado pelo teste JUnit `LicencaDtoKeysContractTest` a partir dos records de
 * `compliance.adapter.in.bff.dto.licenca`. Cada lista abaixo e exaustiva por tipo
 * (`satisfies Record<keyof X, true>`): adicionar ou remover um campo do tipo TS sem atualizar a lista quebra o
 * `tsc`, e divergir do backend quebra este teste. A importacao do JSON depende de `resolveJsonModule`.
 */
import licencasKeys from '../../backend/src/test/resources/contract/licencas-keys.json';
import {
  ExigenciaPais,
  ExportacaoBloqueada,
  Issue,
  LicencaDetalhe,
  LicencaEntrada,
  LicencaKpis,
  LicencaPagina,
  LicencaResumo,
  MotivoBloqueio,
  Opcao,
  Origem,
  PlanoAcao,
  Restricao,
  SincronizacaoResumo,
  StatusOficial,
  TimelineEvento,
  ValidacaoExportacao,
  Verificacao,
} from './licencas';

const keys = <T>(record: Record<keyof T, true>): string[] => Object.keys(record).sort();

const FRONTEND: Record<keyof typeof licencasKeys, string[]> = {
  ExigenciaPaisDTO: keys<ExigenciaPais>({
    certificateType: true,
    level: true,
    issuingBody: true,
    estimatedDays: true,
    validityMonths: true,
    currentCertificateId: true,
    missing: true,
  } satisfies Record<keyof ExigenciaPais, true>),
  ExportacaoBloqueadaDTO: keys<ExportacaoBloqueada>({
    exportId: true,
    exportReference: true,
    reasons: true,
  } satisfies Record<keyof ExportacaoBloqueada, true>),
  IssueDTO: keys<Issue>({
    type: true,
    description: true,
    sourceKind: true,
    sourceId: true,
  } satisfies Record<keyof Issue, true>),
  LicencaDetalheDTO: keys<LicencaDetalhe>({
    id: true,
    licenseNumber: true,
    officialNumber: true,
    licenseType: true,
    companyId: true,
    companyName: true,
    productId: true,
    productName: true,
    destinationCountryCode: true,
    destinationCountryName: true,
    regulatoryBodyId: true,
    regulatoryBodyAcronym: true,
    effectiveStatus: true,
    expiryDate: true,
    daysToExpiry: true,
    complianceScore: true,
    risk: true,
    officialStatus: true,
    version: true,
    issueDate: true,
    responsibleId: true,
    responsibleName: true,
    exportId: true,
    exportReference: true,
    contractId: true,
    productCode: true,
    notes: true,
    scoreCalculatedAt: true,
    verificacoes: true,
  } satisfies Record<keyof LicencaDetalhe, true>),
  LicencaEntradaDTO: keys<LicencaEntrada>({
    officialNumber: true,
    licenseType: true,
    companyId: true,
    productId: true,
    destinationCountryCode: true,
    regulatoryBodyId: true,
    issueDate: true,
    expiryDate: true,
    responsibleId: true,
    exportId: true,
    contractId: true,
    notes: true,
    version: true,
  } satisfies Record<keyof LicencaEntrada, true>),
  LicencaKpisDTO: keys<LicencaKpis>({
    ativas: true,
    vencidas: true,
    vencendo30Dias: true,
    naoConformidades: true,
    exportacoesBloqueadas: true,
    scoreComplianceMedio: true,
  } satisfies Record<keyof LicencaKpis, true>),
  LicencaPaginaDTO: keys<LicencaPagina>({
    content: true,
    page: true,
    size: true,
    totalElements: true,
  } satisfies Record<keyof LicencaPagina, true>),
  LicencaResumoDTO: keys<LicencaResumo>({
    id: true,
    licenseNumber: true,
    officialNumber: true,
    licenseType: true,
    companyId: true,
    companyName: true,
    productId: true,
    productName: true,
    destinationCountryCode: true,
    destinationCountryName: true,
    regulatoryBodyId: true,
    regulatoryBodyAcronym: true,
    effectiveStatus: true,
    expiryDate: true,
    daysToExpiry: true,
    complianceScore: true,
    risk: true,
    officialStatus: true,
    version: true,
  } satisfies Record<keyof LicencaResumo, true>),
  MotivoBloqueioDTO: keys<MotivoBloqueio>({
    rule: true,
    description: true,
    sourceKind: true,
    sourceId: true,
  } satisfies Record<keyof MotivoBloqueio, true>),
  OpcaoDTO: keys<Opcao>({ id: true, nome: true } satisfies Record<keyof Opcao, true>),
  OrigemDTO: keys<Origem>({ kind: true, id: true } satisfies Record<keyof Origem, true>),
  PlanoAcaoDTO: keys<PlanoAcao>({
    id: true,
    title: true,
    description: true,
    responsibleId: true,
    responsibleName: true,
    dueDate: true,
    priority: true,
    status: true,
    version: true,
  } satisfies Record<keyof PlanoAcao, true>),
  RestricaoDTO: keys<Restricao>({
    id: true,
    countryCode: true,
    countryName: true,
    productId: true,
    productName: true,
    type: true,
    severity: true,
    description: true,
    startDate: true,
    endDate: true,
    source: true,
    sourceUrl: true,
  } satisfies Record<keyof Restricao, true>),
  SincronizacaoResumoDTO: keys<SincronizacaoResumo>({
    consulted: true,
    updated: true,
    withoutIntegration: true,
    failed: true,
    notConfigured: true,
  } satisfies Record<keyof SincronizacaoResumo, true>),
  StatusOficialDTO: keys<StatusOficial>({
    status: true,
    source: true,
    environment: true,
    queriedAt: true,
  } satisfies Record<keyof StatusOficial, true>),
  TimelineEventoDTO: keys<TimelineEvento>({
    event: true,
    occurredAt: true,
    userName: true,
    origin: true,
    details: true,
  } satisfies Record<keyof TimelineEvento, true>),
  ValidacaoExportacaoDTO: keys<ValidacaoExportacao>({
    score: true,
    canProceed: true,
    issues: true,
  } satisfies Record<keyof ValidacaoExportacao, true>),
  VerificacaoDTO: keys<Verificacao>({
    type: true,
    status: true,
    applicable: true,
    riskPoints: true,
    sources: true,
    checkedAt: true,
    checkedBy: true,
    notes: true,
  } satisfies Record<keyof Verificacao, true>),
};

describe('Contrato de chaves JSON de licencas (backend x frontend)', () => {
  const backend = licencasKeys as Record<string, string[]>;

  it('cobre exatamente os mesmos DTOs do snapshot do backend', () => {
    expect(Object.keys(FRONTEND).sort()).toEqual(Object.keys(backend).sort());
  });

  for (const dto of Object.keys(FRONTEND) as (keyof typeof licencasKeys)[]) {
    it(`${dto}: chaves do tipo TS iguais as do DTO Java`, () => {
      expect(FRONTEND[dto]).toEqual([...backend[dto]].sort());
    });
  }
});
