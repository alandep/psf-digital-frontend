/**
 * Contrato de chaves JSON backend x frontend para portos (requisitos 2.3, 2.4).
 *
 * O snapshot é gerado pelo teste JUnit `PortoDtoKeysContractTest` a partir dos records de
 * `adapter.in.bff.dto.porto`. Cada lista abaixo é exaustiva por tipo (`satisfies Record<keyof X, true>`):
 * adicionar ou remover um campo do tipo TS sem atualizar a lista quebra o `tsc`, e divergir do backend
 * quebra este teste. A importação do JSON depende de `resolveJsonModule` em tsconfig.json.
 */
import portosKeys from '../../backend/src/test/resources/contract/portos-keys.json';
import { Indicador } from './indicador';
import {
  PortoAlerta,
  PortoCadastroRequest,
  PortoDadosGerais,
  PortoDetalhe,
  PortoDocumento,
  PortoEmbarque,
  PortoEmbarques,
  PortoIndicadoresOperacionais,
  PortoInfraestrutura,
  PortoInsights,
  PortoKpis,
  PortoLista,
  PortoListaItem,
  PortoRankingItem,
  PortoRotaLogistica,
  PortoSimulacaoAlternativa,
  PortoSimulacaoRequest,
  PortoSimulacaoResposta,
  PortoSimulacaoResultado,
} from './portos';

const keys = <T>(record: Record<keyof T, true>): string[] => Object.keys(record).sort();

const FRONTEND: Record<keyof typeof portosKeys, string[]> = {
  Indicador: keys<Indicador<unknown>>({ valor: true, semDados: true, motivo: true } satisfies Record<keyof Indicador<unknown>, true>),
  PortoKpis: keys<PortoKpis>({
    totalPortos: true,
    portosOperacionais: true,
    portosCongestionados: true,
    scoreLogisticoMedio: true,
    embarquesAtivos: true,
  } satisfies Record<keyof PortoKpis, true>),
  PortoListaItem: keys<PortoListaItem>({
    id: true,
    name: true,
    unLocode: true,
    country: true,
    city: true,
    portType: true,
    operator: true,
    annualCapacity: true,
    operationalStatus: true,
    logisticsScore: true,
    congestionLevel: true,
    lastUpdated: true,
  } satisfies Record<keyof PortoListaItem, true>),
  PortoLista: keys<PortoLista>({ items: true, total: true, page: true, size: true } satisfies Record<keyof PortoLista, true>),
  PortoDadosGerais: keys<PortoDadosGerais>({
    id: true,
    portoReferenciaId: true,
    name: true,
    unLocode: true,
    country: true,
    city: true,
    latitude: true,
    longitude: true,
    portType: true,
    operator: true,
    annualCapacity: true,
    operationalStatus: true,
    operatingHours: true,
    lastUpdated: true,
    version: true,
  } satisfies Record<keyof PortoDadosGerais, true>),
  PortoInfraestrutura: keys<PortoInfraestrutura>({
    berthCount: true,
    maxDraft: true,
    storageCapacity: true,
    siloCount: true,
    warehouseCount: true,
    containerYardCapacity: true,
    equipment: true,
    dailyMovementCapacity: true,
    supportedModals: true,
    customsServices: true,
  } satisfies Record<keyof PortoInfraestrutura, true>),
  PortoDetalhe: keys<PortoDetalhe>({ dadosGerais: true, infraestrutura: true } satisfies Record<keyof PortoDetalhe, true>),
  PortoIndicadoresOperacionais: keys<PortoIndicadoresOperacionais>({
    portId: true,
    avgWaitTime: true,
    avgBerthingTime: true,
    avgClearanceTime: true,
    currentOccupancy: true,
    congestionLevel: true,
    dailyMovement: true,
    sampleSize: true,
    lastUpdated: true,
  } satisfies Record<keyof PortoIndicadoresOperacionais, true>),
  PortoRotaLogistica: keys<PortoRotaLogistica>({
    id: true,
    portId: true,
    origin: true,
    destination: true,
    shipmentCount: true,
    avgTime: true,
    avgCost: true,
  } satisfies Record<keyof PortoRotaLogistica, true>),
  PortoDocumento: keys<PortoDocumento>({ kind: true, number: true, status: true } satisfies Record<keyof PortoDocumento, true>),
  PortoEmbarque: keys<PortoEmbarque>({
    id: true,
    portId: true,
    shipmentNumber: true,
    bookingNumber: true,
    containerNumbers: true,
    vesselName: true,
    etd: true,
    eta: true,
    ata: true,
    shipmentStatus: true,
    trackingStatus: true,
    documentos: true,
  } satisfies Record<keyof PortoEmbarque, true>),
  PortoEmbarques: keys<PortoEmbarques>({ ativos: true, entreguesRecentes: true } satisfies Record<keyof PortoEmbarques, true>),
  PortoAlerta: keys<PortoAlerta>({ severity: true, message: true, detectedAt: true } satisfies Record<keyof PortoAlerta, true>),
  PortoRankingItem: keys<PortoRankingItem>({
    position: true,
    portId: true,
    portName: true,
    logisticsScore: true,
    congestionLevel: true,
  } satisfies Record<keyof PortoRankingItem, true>),
  PortoInsights: keys<PortoInsights>({
    portId: true,
    logisticsScore: true,
    alerts: true,
    portRanking: true,
    executiveSummary: true,
    aiNotice: true,
    model: true,
    generatedAt: true,
    cached: true,
  } satisfies Record<keyof PortoInsights, true>),
  PortoCadastroRequest: keys<PortoCadastroRequest>({
    portoReferenciaId: true,
    country: true,
    city: true,
    latitude: true,
    longitude: true,
    portType: true,
    operator: true,
    annualCapacity: true,
    operationalStatus: true,
    operatingHours: true,
    infraestrutura: true,
    version: true,
  } satisfies Record<keyof PortoCadastroRequest, true>),
  PortoSimulacaoRequest: keys<PortoSimulacaoRequest>({
    product: true,
    quantity: true,
    origin: true,
    destination: true,
    incoterm: true,
    date: true,
  } satisfies Record<keyof PortoSimulacaoRequest, true>),
  PortoSimulacaoAlternativa: keys<PortoSimulacaoAlternativa>({
    position: true,
    portId: true,
    port: true,
    routeId: true,
    route: true,
    cost: true,
    time: true,
    delayRate: true,
    sampleSize: true,
  } satisfies Record<keyof PortoSimulacaoAlternativa, true>),
  PortoSimulacaoResultado: keys<PortoSimulacaoResultado>({
    bestPort: true,
    bestRoute: true,
    estimatedCost: true,
    estimatedTime: true,
    eta: true,
    delayRate: true,
    sampleSize: true,
    alternatives: true,
  } satisfies Record<keyof PortoSimulacaoResultado, true>),
  PortoSimulacaoResposta: keys<PortoSimulacaoResposta>({
    resultado: true,
    explanation: true,
    aiNotice: true,
  } satisfies Record<keyof PortoSimulacaoResposta, true>),
};

describe('Contrato de chaves JSON de portos (backend x frontend)', () => {
  const backend = portosKeys as Record<string, string[]>;

  it('cobre exatamente os mesmos DTOs do snapshot do backend', () => {
    expect(Object.keys(FRONTEND).sort()).toEqual(Object.keys(backend).sort());
  });

  for (const dto of Object.keys(FRONTEND) as (keyof typeof portosKeys)[]) {
    it(`${dto}: chaves do tipo TS iguais às do DTO Java`, () => {
      expect(FRONTEND[dto]).toEqual([...backend[dto]].sort());
    });
  }
});
