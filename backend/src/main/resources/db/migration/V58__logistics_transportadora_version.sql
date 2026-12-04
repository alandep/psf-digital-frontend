-- V58__logistics_transportadora_version.sql
-- Controle de concorrencia otimista do cadastro de transportadora (PUT com version, 409 se divergente).
ALTER TABLE transportadora
  ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;
