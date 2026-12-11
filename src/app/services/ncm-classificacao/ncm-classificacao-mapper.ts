import { NcmClassificacaoApi, SalvarNcmClassificacao } from '../../../types/ncm-classificacao-api';
import { NCMClassification } from '../../../types/ncm-classification';

/** BFF (camelCase) -> tela (snake_case). Status deriva de aprovação + revisão humana exigida pela IA. */
export function ncmParaTela(v: NcmClassificacaoApi): NCMClassification {
  const ncm = v.ncmCode ?? '';
  const d = ncm.replace(/\D/g, '');
  const aprov = (v.approvalStatus ?? 'PENDING').toUpperCase();
  const status: NCMClassification['status'] =
    aprov === 'APPROVED' ? 'APPROVED' : aprov === 'REJECTED' ? 'REJECTED' : v.aiRequiresHumanReview ? 'REVIEW' : 'PENDING';
  return {
    classification_id: v.id,
    product_id: v.productId ?? '',
    product_name: v.productName,
    product_code: v.productCode ?? '',
    product_description: v.productDescription ?? '',
    scientific_name: v.scientificName,
    commodity_type: (v.commodityType ?? 'PROCESSADO') as NCMClassification['commodity_type'],
    origin_country: v.originCountry ?? 'Brasil',
    ncm_code: ncm,
    ncm_description: v.ncmDescription ?? '',
    hs_code: v.hsCode ?? d.slice(0, 6),
    hs_description: v.hsDescription,
    ncm_chapter: d.slice(0, 2) || undefined,
    ncm_heading: d.slice(0, 4) || undefined,
    ncm_subheading: d.slice(0, 6) || undefined,
    ncm_item: d.slice(6) || undefined,
    ncm_full_code: ncm,
    export_tax: Number(v.exportTax ?? 0),
    export_license_required: !!v.exportLicenseRequired,
    export_license_type: v.exportLicenseType as NCMClassification['export_license_type'],
    lpco_required: !!v.lpcoRequired,
    lpco_type: v.lpcoType,
    requires_inspection: !!v.requiresInspection,
    inspection_agency: v.inspectionAgency as NCMClassification['inspection_agency'],
    export_restriction: !!v.exportRestriction,
    restriction_description: v.restrictionDescription,
    ai_suggested_ncm: v.aiSuggestedNcm,
    ai_confidence_score: Number(v.aiConfidenceScore ?? 0),
    ai_classification_reason: v.aiClassificationReason,
    ai_auto_classification_enabled: false,
    ai_requires_human_review: !!v.aiRequiresHumanReview,
    ai_classification_status: (v.aiClassificationStatus ?? 'PENDING') as NCMClassification['ai_classification_status'],
    compliance_status: (v.complianceStatus ?? 'WARNING') as NCMClassification['compliance_status'],
    classification_source: (v.classificationSource ?? 'MANUAL') as NCMClassification['classification_source'],
    last_validated_at: v.updatedAt ? new Date(v.updatedAt) : undefined,
    status,
    version: 1,
    created_by: v.createdBy ?? '',
    created_at: v.createdAt ? new Date(v.createdAt) : new Date(),
    updated_at: v.updatedAt ? new Date(v.updatedAt) : undefined,
    approval_status: aprov as NCMClassification['approval_status']
  };
}

/** Tela -> BFF. Status da tela vira aprovação (APPROVED/REJECTED/PENDING). */
export function ncmParaApi(c: Partial<NCMClassification>): Omit<SalvarNcmClassificacao, 'id'> {
  const aprov = c.status === 'APPROVED' || c.status === 'ACTIVE' ? 'APPROVED' : c.status === 'REJECTED' ? 'REJECTED' : c.approval_status ?? 'PENDING';
  const d = (c.ncm_code ?? '').replace(/\D/g, '');
  return {
    productId: c.product_id || undefined,
    productName: c.product_name ?? '',
    productCode: c.product_code,
    productDescription: c.product_description,
    scientificName: c.scientific_name,
    commodityType: c.commodity_type,
    originCountry: c.origin_country,
    ncmCode: c.ncm_code,
    ncmDescription: c.ncm_description,
    hsCode: c.hs_code || (d.length >= 6 ? d.slice(0, 6) : undefined),
    hsDescription: c.hs_description,
    exportTax: c.export_tax ?? 0,
    exportLicenseRequired: !!c.export_license_required,
    exportLicenseType: c.export_license_type,
    lpcoRequired: !!c.lpco_required,
    lpcoType: c.lpco_type,
    requiresInspection: !!c.requires_inspection,
    inspectionAgency: c.inspection_agency,
    exportRestriction: !!c.export_restriction,
    restrictionDescription: c.restriction_description,
    aiSuggestedNcm: c.ai_suggested_ncm,
    aiConfidenceScore: c.ai_confidence_score ?? null,
    aiClassificationReason: c.ai_classification_reason,
    aiRequiresHumanReview: !!c.ai_requires_human_review,
    aiClassificationStatus: c.ai_classification_status,
    complianceStatus: c.compliance_status,
    classificationSource: c.classification_source ?? 'MANUAL',
    approvalStatus: String(aprov)
  };
}
