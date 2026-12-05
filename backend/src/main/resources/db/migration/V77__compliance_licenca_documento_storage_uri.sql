-- V77__compliance_licenca_documento_storage_uri.sql
-- URI completa do objeto (gs://bucket/chave), lida pelo OCR; storage_key continua sendo a chave para URL assinada.
ALTER TABLE licenca_documento ADD COLUMN IF NOT EXISTS storage_uri text;
