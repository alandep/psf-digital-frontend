import { AbstractControl, FormArray, FormControl, FormGroup, ValidationErrors, ValidatorFn, Validators } from '@angular/forms';
import { parseIsoDate, toIsoDate } from '../../../../shared/date/date-utils';
import { iso6346Validator, normalizeContainerNumber } from '../../../../shared/validators/iso6346';
import {
  Container, ContainerInput, ContainerType, Embarque, EmbarqueInput, OpcaoReferencia, ShipmentStatus, TrackingStatus
} from '../../../../../types/embarque';
import { RefOption } from '../../../../services/referencias/referencias.types';

export const UNIDADES = ['MT', 'KG', 'TON'] as const;
export const MODAIS: { value: 'MARITIMO' | 'RODOVIARIO' | 'FERROVIARIO'; label: string }[] = [
  { value: 'MARITIMO', label: 'Marítimo' },
  { value: 'RODOVIARIO', label: 'Rodoviário' },
  { value: 'FERROVIARIO', label: 'Ferroviário' }
];
export const TIPOS_FRETE: { value: 'FCL' | 'LCL' | 'BULK'; label: string }[] = [
  { value: 'FCL', label: 'FCL' },
  { value: 'LCL', label: 'LCL' },
  { value: 'BULK', label: 'Bulk' }
];
/** Tipos de container aceitos pelo backend: exatamente estes quatro. */
export const TIPOS_CONTAINER: ContainerType[] = ['20GP', '40HC', '40HQ', 'BULK'];
export const TIPO_CONTAINER_PADRAO: ContainerType = '40HQ';

export const STATUS_EMBARQUE_LABEL: Record<ShipmentStatus, string> = {
  PLANEJADO: 'Planejado',
  EM_TRANSITO: 'Em trânsito',
  ENTREGUE: 'Entregue',
  CANCELADO: 'Cancelado'
};
export const STATUS_TRACKING_LABEL: Record<TrackingStatus, string> = {
  'On Time': 'No prazo',
  Risk: 'Em risco',
  Delayed: 'Atrasado'
};
/** Matriz de transições permitida (espelha o backend). */
export const TRANSICOES: Record<ShipmentStatus, ShipmentStatus[]> = {
  PLANEJADO: ['EM_TRANSITO', 'CANCELADO'],
  EM_TRANSITO: ['ENTREGUE', 'CANCELADO'],
  ENTREGUE: [],
  CANCELADO: []
};

export function toRefOptions(l: OpcaoReferencia[] | null | undefined): RefOption[] {
  return (l ?? []).map((o) => ({ value: o.id, nome: o.nome }));
}

// --- Validators -----------------------------------------------------------------------------

export function positivo(): ValidatorFn {
  return (c: AbstractControl): ValidationErrors | null => {
    const v = c.value;
    return v === null || v === undefined || v === '' || Number(v) > 0 ? null : { positivo: true };
  };
}

export function urlHttps(): ValidatorFn {
  return (c: AbstractControl): ValidationErrors | null => {
    const v = ((c.value as string | null) ?? '').trim();
    if (!v) return null;
    try {
      const u = new URL(v);
      return u.protocol === 'https:' && !!u.hostname ? null : { https: true };
    } catch {
      return { https: true };
    }
  };
}

/** Data deve ser >= ETD (controle irmão `etd`). */
export function naoAntesDoEtd(): ValidatorFn {
  return (c: AbstractControl): ValidationErrors | null => {
    const etd = c.parent?.get('etd')?.value as Date | null | undefined;
    const v = c.value as Date | null;
    if (!(etd instanceof Date) || !(v instanceof Date) || isNaN(etd.getTime()) || isNaN(v.getTime())) return null;
    return v.getTime() < etd.getTime() ? { antesEtd: true } : null;
  };
}

/** Bruto = tara + líquido, quando os três estão preenchidos. */
export function brutoConsistente(): ValidatorFn {
  return (c: AbstractControl): ValidationErrors | null => {
    const p = c.parent;
    if (!p) return null;
    const g = numOrNull(c.value);
    const t = numOrNull(p.get('tareWeight')?.value);
    const n = numOrNull(p.get('netWeight')?.value);
    if (g === null || t === null || n === null) return null;
    return Math.abs(g - (t + n)) > 0.005 ? { brutoDiferente: true } : null;
  };
}

export function numOrNull(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null;
  const n = Number(v);
  return isNaN(n) ? null : n;
}

// --- Form builders --------------------------------------------------------------------------

const NAO_NEG = [Validators.min(0)];

export function buildContainerGroup(c?: Container): FormGroup {
  const g = new FormGroup({
    id: new FormControl<string | null>(c?.id ?? null),
    containerNumber: new FormControl(c?.containerNumber ?? '', {
      nonNullable: true, validators: [Validators.required, iso6346Validator()]
    }),
    containerType: new FormControl<ContainerType>(c?.containerType ?? TIPO_CONTAINER_PADRAO, {
      nonNullable: true, validators: [Validators.required]
    }),
    sealNumber: new FormControl(c?.sealNumber ?? '', { nonNullable: true, validators: [Validators.maxLength(40)] }),
    tareWeight: new FormControl<number | null>(c?.tareWeight ?? null, NAO_NEG),
    grossWeight: new FormControl<number | null>(c?.grossWeight ?? null, [...NAO_NEG, brutoConsistente()]),
    netWeight: new FormControl<number | null>(c?.netWeight ?? null, NAO_NEG),
    stuffingDate: new FormControl<Date | null>(parseIsoDate(c?.stuffingDate))
  });
  const revalida = () => g.controls['grossWeight'].updateValueAndValidity({ emitEvent: false });
  g.controls['tareWeight'].valueChanges.subscribe(revalida);
  g.controls['netWeight'].valueChanges.subscribe(revalida);
  return g;
}

export function buildEmbarqueForm(): FormGroup {
  const form = new FormGroup({
    shipmentNumber: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(40)] }),
    contractId: new FormControl('', { nonNullable: true }),
    exporterId: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    importerId: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    commodityId: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    quantity: new FormControl<number | null>(null, [Validators.required, positivo()]),
    unit: new FormControl<string>('MT', { nonNullable: true, validators: [Validators.required] }),
    incoterm: new FormControl('', { nonNullable: true, validators: [Validators.required] }),

    transportMode: new FormControl('', { nonNullable: true }),
    vesselId: new FormControl('', { nonNullable: true }),
    vesselImo: new FormControl({ value: '', disabled: true }, { nonNullable: true }),
    shippingCompanyId: new FormControl('', { nonNullable: true }),
    bookingNumber: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(60)] }),
    billOfLadingId: new FormControl('', { nonNullable: true }),
    freightType: new FormControl('', { nonNullable: true }),

    containers: new FormArray<FormGroup>([]),

    portOriginId: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    portDestinationId: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    transshipmentPortId: new FormControl('', { nonNullable: true }),
    routeDescription: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(500)] }),

    etd: new FormControl<Date | null>(null),
    eta: new FormControl<Date | null>(null, [naoAntesDoEtd()]),
    ata: new FormControl<Date | null>(null, [naoAntesDoEtd()]),
    trackingUrl: new FormControl('', { nonNullable: true, validators: [urlHttps()] }),

    freightCost: new FormControl<number | null>(null, NAO_NEG),
    insuranceCost: new FormControl<number | null>(null, NAO_NEG),
    portCharges: new FormControl<number | null>(null, NAO_NEG),
    currency: new FormControl('BRL', { nonNullable: true })
  });
  form.controls['etd'].valueChanges.subscribe(() => {
    form.controls['eta'].updateValueAndValidity({ emitEvent: false });
    form.controls['ata'].updateValueAndValidity({ emitEvent: false });
  });
  return form;
}

export function patchEmbarque(form: FormGroup, e: Embarque): void {
  const containers = form.get('containers') as FormArray;
  containers.clear();
  (e.containers ?? []).forEach((c) => containers.push(buildContainerGroup(c)));
  form.patchValue({
    shipmentNumber: e.shipmentNumber ?? '',
    contractId: e.contractId ?? '',
    exporterId: e.exporterId ?? '',
    importerId: e.importerId ?? '',
    commodityId: e.commodityId ?? '',
    quantity: e.quantity ?? null,
    unit: e.unit ?? 'MT',
    incoterm: e.incoterm ?? '',
    transportMode: e.transportMode ?? '',
    vesselId: e.vesselId ?? '',
    vesselImo: e.vesselImo ?? '',
    shippingCompanyId: e.shippingCompanyId ?? '',
    bookingNumber: e.bookingNumber ?? '',
    billOfLadingId: e.billOfLadingId ?? '',
    freightType: e.freightType ?? '',
    portOriginId: e.portOriginId ?? '',
    portDestinationId: e.portDestinationId ?? '',
    transshipmentPortId: e.transshipmentPortId ?? '',
    routeDescription: e.routeDescription ?? '',
    etd: parseIsoDate(e.etd),
    eta: parseIsoDate(e.eta),
    ata: parseIsoDate(e.ata),
    trackingUrl: e.trackingUrl ?? '',
    freightCost: e.financeiro?.freightCost ?? null,
    insuranceCost: e.financeiro?.insuranceCost ?? null,
    portCharges: e.financeiro?.portCharges ?? null,
    currency: e.financeiro?.currency ?? 'BRL'
  });
  form.markAsPristine();
}

const opt = (v: string | null | undefined): string | undefined => {
  const t = (v ?? '').trim();
  return t ? t : undefined;
};

export function toEmbarqueInput(form: FormGroup, editing: boolean, version?: number): EmbarqueInput {
  const v = form.getRawValue();
  const containers: ContainerInput[] = (v.containers as Record<string, unknown>[]).map((c) => ({
    id: (c['id'] as string | null) ?? undefined,
    containerNumber: normalizeContainerNumber(c['containerNumber'] as string),
    containerType: c['containerType'] as ContainerType,
    sealNumber: opt(c['sealNumber'] as string),
    tareWeight: numOrNull(c['tareWeight']) ?? undefined,
    grossWeight: numOrNull(c['grossWeight']) ?? undefined,
    netWeight: numOrNull(c['netWeight']) ?? undefined,
    stuffingDate: toIsoDate(c['stuffingDate'] as Date | null) ?? undefined
  }));
  const input: EmbarqueInput = {
    shipmentNumber: opt(v.shipmentNumber),
    contractId: opt(v.contractId),
    exporterId: v.exporterId,
    importerId: v.importerId,
    commodityId: v.commodityId,
    quantity: Number(v.quantity),
    unit: v.unit,
    incoterm: opt(v.incoterm),
    transportMode: opt(v.transportMode) as EmbarqueInput['transportMode'],
    vesselId: opt(v.vesselId),
    shippingCompanyId: opt(v.shippingCompanyId),
    bookingNumber: opt(v.bookingNumber),
    billOfLadingId: opt(v.billOfLadingId),
    freightType: opt(v.freightType) as EmbarqueInput['freightType'],
    containers,
    portOriginId: v.portOriginId,
    portDestinationId: v.portDestinationId,
    transshipmentPortId: opt(v.transshipmentPortId),
    routeDescription: opt(v.routeDescription),
    etd: toIsoDate(v.etd) ?? undefined,
    eta: toIsoDate(v.eta) ?? undefined,
    ata: toIsoDate(v.ata) ?? undefined,
    trackingUrl: opt(v.trackingUrl),
    financeiro: {
      freightCost: numOrNull(v.freightCost),
      insuranceCost: numOrNull(v.insuranceCost),
      portCharges: numOrNull(v.portCharges),
      currency: opt(v.currency) ?? null
    }
  };
  if (!editing) input.shipmentStatus = 'PLANEJADO';
  else input.version = version;
  return input;
}

// --- Erros do backend -----------------------------------------------------------------------

/** Converte `containers[0].containerNumber` em `containers.0.containerNumber` e remove prefixo `financeiro.`. */
export function fieldPath(field: string): string {
  return field
    .replace(/^financeiro\./, '')
    .replace(/\[(\d+)\]/g, '.$1')
    .replace(/^\./, '');
}

/** Aba (índice) que contém o controle informado. */
export function abaDoCampo(path: string): number {
  const root = path.split('.')[0];
  if (['shipmentNumber', 'contractId', 'exporterId', 'importerId', 'commodityId', 'quantity', 'unit', 'incoterm'].includes(root)) return 0;
  if (['transportMode', 'vesselId', 'shippingCompanyId', 'bookingNumber', 'billOfLadingId', 'freightType'].includes(root)) return 1;
  if (root === 'containers') return 2;
  if (['portOriginId', 'portDestinationId', 'transshipmentPortId', 'routeDescription'].includes(root)) return 3;
  if (['etd', 'eta', 'ata', 'trackingUrl', 'shipmentStatus'].includes(root)) return 4;
  return 7;
}

export function formatMoney(v: number | null | undefined, currency: string | null | undefined): string {
  if (v === null || v === undefined) return '—';
  try {
    return v.toLocaleString('pt-BR', { style: 'currency', currency: currency || 'BRL' });
  } catch {
    return v.toLocaleString('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 }) + (currency ? ` ${currency}` : '');
  }
}
