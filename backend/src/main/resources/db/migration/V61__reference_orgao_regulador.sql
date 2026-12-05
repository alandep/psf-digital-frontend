-- V61__reference_orgao_regulador.sql
-- Catalogo de orgaos reguladores (dado de referencia). Linhas globais (organization_id NULL, somente
-- leitura) e proprias do Tenant. Leitura: globais + do Tenant; escrita: somente do Tenant (mesmo
-- modelo de certificate_requirement, V45).
-- RBAC (V60 nao existe): as concessoes de tela sao calculadas em codigo por AccessPolicyService
-- (papel + modulo do plano), sem tabela; as telas logistica/navios, logistica/containers e
-- compliance/licencas ja herdam mod.logistics e mod.compliance pelo prefixo.
CREATE TABLE IF NOT EXISTS orgao_regulador (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid,
  sigla text NOT NULL,
  nome text NOT NULL,
  pais_codigo char(2) NOT NULL DEFAULT 'BR',
  tipo text NOT NULL,
  integracao text NOT NULL DEFAULT 'NENHUMA',
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_orgao_regulador_tipo CHECK (tipo IN ('ADUANEIRO','AGROPECUARIO','SANITARIO','AMBIENTAL','METROLOGICO','SEGURANCA','ENERGIA','MINERACAO','OUTRO')),
  CONSTRAINT ck_orgao_regulador_integracao CHECK (integracao IN ('SISCOMEX','MAPA','NENHUMA'))
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_orgao_regulador_sigla
  ON orgao_regulador (COALESCE(organization_id, '00000000-0000-0000-0000-000000000000'::uuid), upper(sigla));
CREATE INDEX IF NOT EXISTS idx_orgao_regulador_org ON orgao_regulador (organization_id);

ALTER TABLE orgao_regulador ENABLE ROW LEVEL SECURITY;
ALTER TABLE orgao_regulador FORCE ROW LEVEL SECURITY;
CREATE POLICY orgao_regulador_select ON orgao_regulador FOR SELECT
  USING (organization_id IS NULL OR organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
CREATE POLICY orgao_regulador_insert ON orgao_regulador FOR INSERT
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
CREATE POLICY orgao_regulador_update ON orgao_regulador FOR UPDATE
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
CREATE POLICY orgao_regulador_delete ON orgao_regulador FOR DELETE
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

-- Carga de referencia: orgaos federais reais. O dono da tabela precisa escrever linhas com
-- organization_id NULL, entao o FORCE e suspenso so durante a carga (como em V45).
-- integracao: SISCOMEX (Receita Federal) e MAPA (Vigiagro) tem consulta somente leitura no EIP;
-- os demais ficam NENHUMA e devolvem "Orgao sem integracao" na sincronizacao.
ALTER TABLE orgao_regulador NO FORCE ROW LEVEL SECURITY;
INSERT INTO orgao_regulador (organization_id, sigla, nome, pais_codigo, tipo, integracao) VALUES
  (NULL, 'MAPA', 'Ministério da Agricultura e Pecuária (MAPA/Vigiagro)', 'BR', 'AGROPECUARIO', 'MAPA'),
  (NULL, 'ANVISA', 'Agência Nacional de Vigilância Sanitária', 'BR', 'SANITARIO', 'NENHUMA'),
  (NULL, 'IBAMA', 'Instituto Brasileiro do Meio Ambiente e dos Recursos Naturais Renováveis', 'BR', 'AMBIENTAL', 'NENHUMA'),
  (NULL, 'RFB', 'Receita Federal do Brasil', 'BR', 'ADUANEIRO', 'SISCOMEX'),
  (NULL, 'INMETRO', 'Instituto Nacional de Metrologia, Qualidade e Tecnologia', 'BR', 'METROLOGICO', 'NENHUMA'),
  (NULL, 'PF', 'Polícia Federal', 'BR', 'SEGURANCA', 'NENHUMA'),
  (NULL, 'EXERCITO', 'Exército Brasileiro (Fiscalização de Produtos Controlados)', 'BR', 'SEGURANCA', 'NENHUMA'),
  (NULL, 'ANP', 'Agência Nacional do Petróleo, Gás Natural e Biocombustíveis', 'BR', 'ENERGIA', 'NENHUMA'),
  (NULL, 'ANM', 'Agência Nacional de Mineração', 'BR', 'MINERACAO', 'NENHUMA')
ON CONFLICT DO NOTHING;
ALTER TABLE orgao_regulador FORCE ROW LEVEL SECURITY;

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON orgao_regulador TO eip_app;
  END IF;
END $$;
