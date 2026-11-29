# ⛔ NÃO EXECUTAR — Etapa 4 (Cloud Run) — aguardando autorização
#
# Segredo da chave de cifra das credenciais de integrações governamentais (Siscomex).
# Ver docs/integrations-government.md, seção 4/5.
#
# Este arquivo cria SOMENTE o recipiente do segredo (sem google_secret_manager_secret_version):
# o valor NUNCA é versionado no Terraform nem no Git. Antes do deploy, um operador adiciona a
# versão manualmente (32 bytes em Base64), por exemplo:
#   openssl rand -base64 32 | gcloud secrets versions add eip-integration-encryption-key --data-file=-
#
# No profile cloud o backend NÃO sobe sem EIP_INTEGRATION_ENCRYPTION_KEY (fail-fast intencional).

variable "integration_encryption_key_secret_id" {
  description = "secret_id (nome) do Secret Manager com a chave AES-256 (Base64, 32 bytes) das credenciais de integração."
  type        = string
  default     = "eip-integration-encryption-key"
}

resource "google_secret_manager_secret" "integration_encryption_key" {
  project   = var.project_id
  secret_id = var.integration_encryption_key_secret_id

  replication {
    auto {}
  }

  depends_on = [google_project_service.etapa4]
}

# secretAccessor POR SECRET (least-privilege) para a GSA de runtime do Cloud Run.
resource "google_secret_manager_secret_iam_member" "run_integration_encryption_key" {
  project   = var.project_id
  secret_id = google_secret_manager_secret.integration_encryption_key.secret_id
  role      = "roles/secretmanager.secretAccessor"
  member    = "serviceAccount:${google_service_account.run.email}" # eip-run@eip-ai-prod.iam.gserviceaccount.com
}