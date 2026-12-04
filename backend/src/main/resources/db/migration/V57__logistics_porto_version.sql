-- V57__logistics_porto_version.sql
-- Versao de bloqueio otimista do cadastro de portos (PUT /bff/logistica/portos/{id}, 409 se divergir).
-- Linhas existentes comecam em 0. RLS e grants da tabela porto cobrem a coluna nova.
ALTER TABLE porto
  ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;
