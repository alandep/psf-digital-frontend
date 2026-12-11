# ⛔ NÃO EXECUTAR — Etapa 4 (Cloud Run) — aguardando autorização
#
# Variáveis da ETAPA 4 (Cloud Run). Nenhum segredo aqui — apenas nomes/identificadores.
# Cada etapa tem state próprio; a SA deployer (Etapa 1), os secrets e o Cloud SQL (Etapa 3)
# são referenciados pelos nomes/e-mails determinísticos conhecidos.

variable "project_id" {
  description = "Projeto GCP de produção pré-existente (criado pelo usuário no Console, com billing ativo)."
  type        = string
  default     = "eip-ai-prod"
}

variable "region" {
  description = "Região oficial de produção (São Paulo)."
  type        = string
  default     = "southamerica-east1"
}

# A SA deployer é criada na Etapa 1. Esta etapa tem state próprio, então a referenciamos
# pelo e-mail conhecido (account_id fixo "deployer") para conceder as roles incrementais.
variable "deployer_account_id" {
  description = "account_id da SA de deploy criada na Etapa 1."
  type        = string
  default     = "deployer"
}

# --- Signer SA + bucket de documentos (fluxo de Signed URL V4). Nenhum segredo aqui. ---

variable "signer_account_id" {
  description = "account_id do signer SA que assina as Signed URLs V4 (identidade que o GCS valida)."
  type        = string
  default     = "eip-signer"
}

variable "documents_bucket" {
  description = "Nome do bucket GCS de documentos (binding de bucket do signer, restrito a este bucket)."
  type        = string
  default     = "eip-ai-prod-documents"
}

# --- Secrets de senha de banco (secretAccessor POR SECRET na GSA de runtime). Nenhum segredo aqui. ---

variable "db_app_password_secret_id" {
  description = "secret_id (nome) do Secret Manager com a senha do usuário de app (eip_app)."
  type        = string
  default     = "eip-db-app-password"
}

variable "db_reporting_password_secret_id" {
  description = "secret_id (nome) do Secret Manager com a senha do usuário de reporting (eip_report)."
  type        = string
  default     = "eip-db-reporting-password"
}

# --- Cloud SQL (Etapa 3). Connection name usado pelo connector embutido do Cloud Run. ---

variable "sql_connection_name" {
  description = "Connection name da instância Cloud SQL (projeto:regiao:instancia) — habilita o connector embutido do Cloud Run."
  type        = string
  default     = "eip-ai-prod:southamerica-east1:eip-sql"
}

# --- Imagem do container (Artifact Registry, Etapa 2). ---

variable "image" {
  description = <<-EOT
    Imagem do backend no Artifact Registry (Etapa 2). O SHA REAL é injetado pelo CD a cada deploy
    (ex.: via -var="image=.../eip-backend:<sha>"); o default abaixo é apenas um PLACEHOLDER para
    manter o arquivo declarativo válido. NÃO comitar um SHA real como default.
  EOT
  type        = string
  default     = "southamerica-east1-docker.pkg.dev/eip-ai-prod/eip-backend/eip-backend:GIT_SHA_PLACEHOLDER"
}

# --- Domínio público do backend (domain mapping do Cloud Run). ---

variable "domain" {
  description = "Domínio customizado do backend (domain mapping do Cloud Run, TLS gerenciado automático)."
  type        = string
  default     = "api.iaexport.com.br"
}

variable "enable_domain_mapping" {
  description = "Habilita o domain mapping api.iaexport.com.br. FALSE por padrão: NÃO suportado em southamerica-east1 (Error 501) e evitamos LB na degustação. Arquitetura futura."
  type        = bool
  default     = false
}

# --- MFA (TOTP) e e-mail transacional (Brevo). Secrets: apenas os NOMES; valores no Secret Manager. ---

variable "mfa_encryption_key_secret_id" {
  description = "secret_id (nome) do Secret Manager com a chave AES-256 (base64, 32 bytes) que protege os segredos TOTP."
  type        = string
  default     = "eip-mfa-encryption-key"
}

variable "mail_user_secret_id" {
  description = "secret_id (nome) do Secret Manager com o login SMTP do Brevo."
  type        = string
  default     = "eip-mail-user"
}

variable "mail_password_secret_id" {
  description = "secret_id (nome) do Secret Manager com a chave SMTP do Brevo."
  type        = string
  default     = "eip-mail-password"
}

variable "mail_from" {
  description = "Remetente verificado no Brevo, ex.: no-reply@iaexport.com.br."
  type        = string
  default     = "noreply@iaexport.com.br"
}

variable "app_base_url" {
  description = "URL pública do SPA usada nos links enviados por e-mail."
  type        = string
  default     = "https://iaexport.com.br"
}

variable "super_admin_emails" {
  description = "E-mails (separados por vírgula) com acesso às telas de super-admin."
  type        = string
  default     = "alan.francoprg@gmail.com"
}

# --- Cobrança (Asaas). Secrets: apenas os NOMES; valores no Secret Manager. ---

variable "asaas_api_key_secret_id" {
  description = "secret_id (nome) do Secret Manager com a chave de API do Asaas."
  type        = string
  default     = "eip-asaas-api-key"
}

variable "asaas_webhook_token_secret_id" {
  description = "secret_id (nome) do Secret Manager com o token de autenticação do webhook do Asaas."
  type        = string
  default     = "eip-asaas-webhook-token"
}

variable "asaas_base_url" {
  description = "URL base da API do Asaas. Default = produção; sandbox = https://api-sandbox.asaas.com/v3."
  type        = string
  default     = "https://api.asaas.com/v3"
}

variable "billing_issuer_cnpj" {
  description = "CNPJ do emissor da cobrança."
  type        = string
  default     = ""
}

variable "sales_email" {
  description = "E-mail do comercial (contato de vendas)."
  type        = string
  default     = "comercial@iaexport.com.br"
}

variable "gcp_tenant_provisioning_enabled" {
  description = "\"false\" desliga a criação de tenant no Identity Platform."
  type        = string
  default     = "false" # desligado ate o multi-tenancy do Identity Platform ser ativado
}
