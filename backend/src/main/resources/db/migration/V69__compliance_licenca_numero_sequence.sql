-- V69__compliance_licenca_numero_sequence.sql
-- Sequencia do numero interno da licenca (LIC-AAAA-NNNNN) por Tenant e ano. Incremento atomico por
-- INSERT ... ON CONFLICT DO UPDATE ... RETURNING (mesmo padrao de bill_of_lading_number_sequence, V48).
CREATE TABLE IF NOT EXISTS licenca_numero_sequence (
  organization_id uuid NOT NULL,
  ano integer NOT NULL,
  ultimo_valor bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (organization_id, ano)
);
ALTER TABLE licenca_numero_sequence ENABLE ROW LEVEL SECURITY;
ALTER TABLE licenca_numero_sequence FORCE ROW LEVEL SECURITY;
CREATE POLICY licenca_numero_sequence_isolation ON licenca_numero_sequence
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON licenca_numero_sequence TO eip_app;
  END IF;
END $$;
