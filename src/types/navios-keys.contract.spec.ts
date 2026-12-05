/**
 * Contrato de chaves JSON backend x frontend para navios (requisitos 21.10 e 21.11).
 *
 * O snapshot é gerado pelo teste JUnit `NavioDtoKeysContractTest` a partir dos records de
 * `adapter.in.bff.dto.navio`. Cada lista abaixo é exaustiva por tipo (`satisfies Record<keyof X, true>`):
 * adicionar ou remover um campo do tipo TS sem atualizar a lista quebra o `tsc`, e divergir do backend
 * quebra este teste. A importação do JSON depende de `resolveJsonModule` em tsconfig.json.
 */
import naviosKeys from '../../backend/src/test/resources/contract/navios-keys.json';
import {
  NavioContainerVinculado,
  NavioDetalhe,
  NavioEmbarqueVinculado,
  NavioEntrada,
  NavioEscala,
  NavioEspecificacoes,
  NavioIa,
  NavioKpis,
  NavioPagina,
  NavioResumo,
  NavioViagemAtual,
} from './navios';

const keys = <T>(record: Record<keyof T, true>): string[] => Object.keys(record).sort();

const FRONTEND: Record<keyof typeof naviosKeys, string[]> = {
  NavioResumoDTO: keys<NavioResumo>({
    id: true,
    name: true,
    imoNumber: true,
    flagCode: true,
    flagName: true,
    vesselType: true,
    capacity: true,
    capacityUnit: true,
    operatorId: true,
    operatorName: true,
    location: true,
    eta: true,
    status: true,
    delayed: true,
    delayDays: true,
    linkedShipmentsCount: true,
    version: true,
  } satisfies Record<keyof NavioResumo, true>),
  NavioKpisDTO: keys<NavioKpis>({
    totalRastreados: true,
    emTransito: true,
    noPorto: true,
    semViagem: true,
    comAlertaAtraso: true,
  } satisfies Record<keyof NavioKpis, true>),
  NavioPaginaDTO: keys<NavioPagina>({
    content: true,
    page: true,
    size: true,
    totalElements: true,
  } satisfies Record<keyof NavioPagina, true>),
  NavioEspecificacoesDTO: keys<NavioEspecificacoes>({
    owner: true,
    operatorName: true,
    yearBuilt: true,
    length: true,
    beam: true,
    draft: true,
    grossTonnage: true,
    deadweight: true,
    capacity: true,
    capacityUnit: true,
  } satisfies Record<keyof NavioEspecificacoes, true>),
  NavioViagemAtualDTO: keys<NavioViagemAtual>({
    voyageNumber: true,
    originPortName: true,
    destinationPortName: true,
    eta: true,
    etaOriginal: true,
    etd: true,
    shipmentId: true,
    shipmentNumber: true,
  } satisfies Record<keyof NavioViagemAtual, true>),
  NavioIaDTO: keys<NavioIa>({
    text: true,
    model: true,
    generatedAt: true,
    cached: true,
    aiNotice: true,
  } satisfies Record<keyof NavioIa, true>),
  NavioDetalheDTO: keys<NavioDetalhe>({
    id: true,
    name: true,
    imoNumber: true,
    flagCode: true,
    flagName: true,
    vesselType: true,
    capacity: true,
    capacityUnit: true,
    operatorId: true,
    operatorName: true,
    location: true,
    eta: true,
    status: true,
    delayed: true,
    delayDays: true,
    linkedShipmentsCount: true,
    version: true,
    especificacoes: true,
    viagemAtual: true,
    semDados: true,
    ia: true,
  } satisfies Record<keyof NavioDetalhe, true>),
  NavioEscalaDTO: keys<NavioEscala>({
    shipmentId: true,
    shipmentNumber: true,
    portName: true,
    countryName: true,
    role: true,
    arrivalDate: true,
    arrivalKind: true,
    departureDate: true,
  } satisfies Record<keyof NavioEscala, true>),
  NavioContainerVinculadoDTO: keys<NavioContainerVinculado>({
    id: true,
    containerNumber: true,
    size: true,
    status: true,
  } satisfies Record<keyof NavioContainerVinculado, true>),
  NavioEmbarqueVinculadoDTO: keys<NavioEmbarqueVinculado>({
    shipmentId: true,
    shipmentNumber: true,
    shipmentStatus: true,
    exporterName: true,
    importerName: true,
    portOriginName: true,
    portDestinationName: true,
    etd: true,
    eta: true,
    delayDays: true,
    containerCount: true,
    containers: true,
  } satisfies Record<keyof NavioEmbarqueVinculado, true>),
  NavioEntradaDTO: keys<NavioEntrada>({
    name: true,
    imoNumber: true,
    flagCode: true,
    vesselType: true,
    capacity: true,
    capacityUnit: true,
    operatorId: true,
    voyageNumber: true,
    version: true,
    owner: true,
    yearBuilt: true,
    length: true,
    beam: true,
    draft: true,
    grossTonnage: true,
    deadweight: true,
  } satisfies Record<keyof NavioEntrada, true>),
};

describe('Contrato de chaves JSON de navios (backend x frontend)', () => {
  const backend = naviosKeys as Record<string, string[]>;

  it('cobre exatamente os mesmos DTOs do snapshot do backend', () => {
    expect(Object.keys(FRONTEND).sort()).toEqual(Object.keys(backend).sort());
  });

  for (const dto of Object.keys(FRONTEND) as (keyof typeof naviosKeys)[]) {
    it(`${dto}: chaves do tipo TS iguais às do DTO Java`, () => {
      expect(FRONTEND[dto]).toEqual([...backend[dto]].sort());
    });
  }
});
