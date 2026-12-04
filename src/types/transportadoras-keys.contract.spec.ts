/**
 * Contrato de chaves JSON backend x frontend para transportadoras (requisitos 2.3, 2.4).
 *
 * O snapshot é gerado pelo teste JUnit `TransportadoraDtoKeysSnapshotTest` a partir dos records de
 * `adapter.in.bff.dto.transportadora`. Cada lista abaixo é exaustiva por tipo
 * (`satisfies Record<keyof X, true>`): adicionar ou remover um campo do tipo TS sem atualizar a lista
 * quebra o `tsc`, e divergir do backend quebra este teste. A importação do JSON depende de
 * `resolveJsonModule` em tsconfig.spec.json.
 */
import transportadorasKeys from '../../backend/src/test/resources/contract/transportadoras-keys.json';
import type {
  RotaFrequente,
  TransportadoraAlerta,
  TransportadoraCadastrais,
  TransportadoraCadastroRequest,
  TransportadoraDesempenho,
  TransportadoraDetalhe,
  TransportadoraEmbarqueLigado,
  TransportadoraInsights,
  TransportadoraKpis,
  TransportadoraLista,
  TransportadoraListaItem,
  TransportadoraOpcao,
  TransportadoraRankingItem,
  TransportadoraServicosCobertura,
  TransportadoraSimulacaoRequest,
  TransportadoraSimulacaoResultado,
  TransportadoraSugestao,
  TransportadoraTextoIa,
} from './transportadoras';

const keys = <T>(record: Record<keyof T, true>): string[] => Object.keys(record).sort();

const FRONTEND: Record<keyof typeof transportadorasKeys, string[]> = {
  RotaFrequente: keys<RotaFrequente>({
    origin: true, destination: true, shipmentCount: true, avgTimeDays: true, avgFreightCost: true,
  } satisfies Record<keyof RotaFrequente, true>),
  TransportadoraAlerta: keys<TransportadoraAlerta>({
    severity: true, code: true, message: true,
  } satisfies Record<keyof TransportadoraAlerta, true>),
  TransportadoraCadastrais: keys<TransportadoraCadastrais>({
    id: true, razaoSocial: true, nomeFantasia: true, cnpj: true, modalPrincipal: true, country: true,
    state: true, city: true, address: true, commercialContact: true, phone: true, email: true,
    website: true, status: true, createdAt: true, updatedAt: true, version: true,
  } satisfies Record<keyof TransportadoraCadastrais, true>),
  TransportadoraCadastroRequest: keys<TransportadoraCadastroRequest>({
    razaoSocial: true, nomeFantasia: true, cnpj: true, modalPrincipal: true, country: true, state: true,
    city: true, address: true, commercialContact: true, phone: true, email: true, website: true,
    status: true, version: true,
  } satisfies Record<keyof TransportadoraCadastroRequest, true>),
  TransportadoraDesempenho: keys<TransportadoraDesempenho>({
    score: true, punctuality: true, sla: true, avgDeliveryTimeDays: true, costPerTon: true,
    totalDeliveries: true,
  } satisfies Record<keyof TransportadoraDesempenho, true>),
  TransportadoraDetalhe: keys<TransportadoraDetalhe>({
    cadastrais: true, servicosCobertura: true, desempenho: true, embarquesLigados: true,
    totalEmbarquesLigados: true, iaInsights: true,
  } satisfies Record<keyof TransportadoraDetalhe, true>),
  TransportadoraEmbarqueLigado: keys<TransportadoraEmbarqueLigado>({
    id: true, shipmentNumber: true, portOriginName: true, portDestinationName: true, transportMode: true,
    quantity: true, unit: true, etd: true, eta: true, ata: true, delayDays: true, shipmentStatus: true,
    trackingStatus: true,
  } satisfies Record<keyof TransportadoraEmbarqueLigado, true>),
  TransportadoraInsights: keys<TransportadoraInsights>({
    score: true, alerts: true, ia: true,
  } satisfies Record<keyof TransportadoraInsights, true>),
  TransportadoraKpis: keys<TransportadoraKpis>({
    totalTransportadoras: true, ativas: true, transportadorasComEntregas: true, scoreMedio: true,
    slaMedio: true, custoMedioPorTonelada: true,
  } satisfies Record<keyof TransportadoraKpis, true>),
  TransportadoraLista: keys<TransportadoraLista>({
    items: true, page: true, size: true, totalElements: true,
  } satisfies Record<keyof TransportadoraLista, true>),
  TransportadoraListaItem: keys<TransportadoraListaItem>({
    id: true, razaoSocial: true, nomeFantasia: true, cnpj: true, modalPrincipal: true, country: true,
    state: true, city: true, status: true, score: true, sla: true, custoPorTonelada: true,
    totalEntregas: true,
  } satisfies Record<keyof TransportadoraListaItem, true>),
  TransportadoraOpcao: keys<TransportadoraOpcao>({
    id: true, nome: true, cnpj: true, status: true,
  } satisfies Record<keyof TransportadoraOpcao, true>),
  TransportadoraRankingItem: keys<TransportadoraRankingItem>({
    position: true, carrierId: true, carrierName: true, sla: true, costPerTon: true, availability: true,
    sampleSize: true,
  } satisfies Record<keyof TransportadoraRankingItem, true>),
  TransportadoraServicosCobertura: keys<TransportadoraServicosCobertura>({
    modalPrincipal: true, modaisOperados: true, portos: true, paises: true, rotasFrequentes: true,
    amostraEmbarques: true,
  } satisfies Record<keyof TransportadoraServicosCobertura, true>),
  TransportadoraSimulacaoRequest: keys<TransportadoraSimulacaoRequest>({
    origin: true, destination: true, product: true, quantity: true, modal: true, incoterm: true,
    desiredDate: true,
  } satisfies Record<keyof TransportadoraSimulacaoRequest, true>),
  TransportadoraSimulacaoResultado: keys<TransportadoraSimulacaoResultado>({
    semDados: true, motivo: true, bestCarrierId: true, bestCarrier: true, estimatedCost: true,
    estimatedTime: true, eta: true, availability: true, sampleSize: true, ranking: true,
    aiExplanation: true, aiUnavailableReason: true,
  } satisfies Record<keyof TransportadoraSimulacaoResultado, true>),
  TransportadoraSugestao: keys<TransportadoraSugestao>({
    action: true, reason: true,
  } satisfies Record<keyof TransportadoraSugestao, true>),
  TransportadoraTextoIa: keys<TransportadoraTextoIa>({
    executiveSummary: true, suggestions: true, model: true, generatedAt: true, cached: true,
    unavailableReason: true,
  } satisfies Record<keyof TransportadoraTextoIa, true>),
};

describe('Contrato de chaves JSON de transportadoras (backend x frontend)', () => {
  const backend = transportadorasKeys as Record<string, string[]>;

  it('cobre exatamente os mesmos DTOs do snapshot do backend', () => {
    expect(Object.keys(FRONTEND).sort()).toEqual(Object.keys(backend).sort());
  });

  for (const dto of Object.keys(FRONTEND) as (keyof typeof transportadorasKeys)[]) {
    it(`${dto}: chaves do tipo TS iguais às do DTO Java`, () => {
      expect(FRONTEND[dto]).toEqual([...backend[dto]].sort());
    });
  }
});
