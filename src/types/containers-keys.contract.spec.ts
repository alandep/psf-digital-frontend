/**
 * Contrato de chaves JSON backend x frontend para containers (requisitos 21.10 e 21.11).
 *
 * O snapshot é gerado pelo teste JUnit `ContainerDtoKeysContractTest` a partir dos records de
 * `adapter.in.bff.dto.container`. Cada lista abaixo é exaustiva por tipo (`satisfies Record<keyof X, true>`):
 * adicionar ou remover um campo do tipo TS sem atualizar a lista quebra o `tsc`, e divergir do backend quebra este
 * teste. A importação do JSON depende de `resolveJsonModule` em tsconfig.spec.json.
 */
import containersKeys from '../../backend/src/test/resources/contract/containers-keys.json';
import {
  ContainerArquivo,
  ContainerArquivoDownload,
  ContainerChips,
  ContainerDatas,
  ContainerDemurrage,
  ContainerDetalhe,
  ContainerEntrada,
  ContainerIa,
  ContainerInformacoes,
  ContainerKpis,
  ContainerOcrAplicar,
  ContainerOcrResultado,
  ContainerOcrSugestao,
  ContainerPagina,
  ContainerResumo,
  ContainerResumoLista,
  ContainerStatusEntrada,
} from './containers';

const keys = <T>(record: Record<keyof T, true>): string[] => Object.keys(record).sort();

const FRONTEND: Record<keyof typeof containersKeys, string[]> = {
  ContainerArquivoDTO: keys<ContainerArquivo>({
    id: true,
    containerId: true,
    docKind: true,
    fileName: true,
    mime: true,
    sizeBytes: true,
    uploadedBy: true,
    uploadedAt: true,
    ocrExecutado: true,
  } satisfies Record<keyof ContainerArquivo, true>),
  ContainerArquivoDownloadDTO: keys<ContainerArquivoDownload>({
    url: true,
    expiresAt: true,
  } satisfies Record<keyof ContainerArquivoDownload, true>),
  ContainerChipsDTO: keys<ContainerChips>({
    todos: true,
    porStatus: true,
  } satisfies Record<keyof ContainerChips, true>),
  ContainerDatasDTO: keys<ContainerDatas>({
    gateInDate: true,
    loadDate: true,
    dischargeDate: true,
    gateOutDate: true,
    returnDate: true,
    updatedAt: true,
  } satisfies Record<keyof ContainerDatas, true>),
  ContainerDemurrageDTO: keys<ContainerDemurrage>({
    freeDays: true,
    daysUsed: true,
    freeDaysRemaining: true,
    excessDays: true,
    demurrageDailyRate: true,
    demurrageCost: true,
    detentionDays: true,
    detentionCost: true,
    accumulatedCost: true,
    projectedCost: true,
    currency: true,
    semDados: true,
  } satisfies Record<keyof ContainerDemurrage, true>),
  ContainerDetalheDTO: keys<ContainerDetalhe>({
    id: true,
    containerNumber: true,
    size: true,
    equipmentType: true,
    status: true,
    location: true,
    vesselId: true,
    vesselName: true,
    bookingNumber: true,
    shipmentId: true,
    shipmentNumber: true,
    freeDays: true,
    freeDaysRemaining: true,
    demurrageRisk: true,
    updatedAt: true,
    version: true,
    informacoes: true,
    datas: true,
    demurrage: true,
    ia: true,
  } satisfies Record<keyof ContainerDetalhe, true>),
  ContainerEntradaDTO: keys<ContainerEntrada>({
    containerNumber: true,
    size: true,
    equipmentType: true,
    shipmentId: true,
    vesselId: true,
    bookingNumber: true,
    billOfLadingId: true,
    commodityId: true,
    shipperId: true,
    consigneeId: true,
    grossWeight: true,
    sealNumber: true,
    originPortId: true,
    destinationPortId: true,
    freeDays: true,
    demurrageDailyRate: true,
    detentionDailyRate: true,
    detentionFreeDays: true,
    version: true,
  } satisfies Record<keyof ContainerEntrada, true>),
  ContainerIaDTO: keys<ContainerIa>({
    text: true,
    model: true,
    generatedAt: true,
    cached: true,
    aiNotice: true,
  } satisfies Record<keyof ContainerIa, true>),
  ContainerInformacoesDTO: keys<ContainerInformacoes>({
    shipperId: true,
    shipperName: true,
    consigneeId: true,
    consigneeName: true,
    commodityId: true,
    commodityName: true,
    grossWeight: true,
    sealNumber: true,
    billOfLadingId: true,
    billOfLadingNumber: true,
    originPortId: true,
    originPortName: true,
    destinationPortId: true,
    destinationPortName: true,
    exportId: true,
    exportReference: true,
  } satisfies Record<keyof ContainerInformacoes, true>),
  ContainerKpisDTO: keys<ContainerKpis>({
    totalAtivos: true,
    riscoDemurrage: true,
    custoDemurrageTotal: true,
    custoMoeda: true,
    dwellTimeMedio: true,
  } satisfies Record<keyof ContainerKpis, true>),
  ContainerOcrAplicarDTO: keys<ContainerOcrAplicar>({
    campos: true,
    version: true,
  } satisfies Record<keyof ContainerOcrAplicar, true>),
  ContainerOcrResultadoDTO: keys<ContainerOcrResultado>({
    arquivoId: true,
    docKind: true,
    ocrDisponivel: true,
    score: true,
    needsReview: true,
    discrepancias: true,
    sugestoes: true,
  } satisfies Record<keyof ContainerOcrResultado, true>),
  ContainerOcrSugestaoDTO: keys<ContainerOcrSugestao>({
    campo: true,
    valorAtual: true,
    valorSugerido: true,
    confianca: true,
  } satisfies Record<keyof ContainerOcrSugestao, true>),
  ContainerPaginaDTO: keys<ContainerPagina>({
    content: true,
    page: true,
    size: true,
    totalElements: true,
  } satisfies Record<keyof ContainerPagina, true>),
  ContainerResumoDTO: keys<ContainerResumo>({
    id: true,
    containerNumber: true,
    size: true,
    equipmentType: true,
    status: true,
    location: true,
    vesselId: true,
    vesselName: true,
    bookingNumber: true,
    shipmentId: true,
    shipmentNumber: true,
    freeDays: true,
    freeDaysRemaining: true,
    demurrageRisk: true,
    updatedAt: true,
    version: true,
  } satisfies Record<keyof ContainerResumo, true>),
  ContainerResumoListaDTO: keys<ContainerResumoLista>({
    kpis: true,
    chips: true,
  } satisfies Record<keyof ContainerResumoLista, true>),
  ContainerStatusEntradaDTO: keys<ContainerStatusEntrada>({
    status: true,
    date: true,
    version: true,
  } satisfies Record<keyof ContainerStatusEntrada, true>),
};

describe('Contrato de chaves JSON de containers (backend x frontend)', () => {
  const backend = containersKeys as Record<string, string[]>;

  it('cobre exatamente os mesmos DTOs do snapshot do backend', () => {
    expect(Object.keys(FRONTEND).sort()).toEqual(Object.keys(backend).sort());
  });

  for (const dto of Object.keys(FRONTEND) as (keyof typeof containersKeys)[]) {
    it(`${dto}: chaves do tipo TS iguais às do DTO Java`, () => {
      expect(FRONTEND[dto]).toEqual([...backend[dto]].sort());
    });
  }
});
