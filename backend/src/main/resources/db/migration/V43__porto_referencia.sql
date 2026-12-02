-- V43__porto_referencia.sql
-- Tabela global (somente leitura) de portos/aeroportos de referencia (UN/LOCODE).
-- Nao e escopada por tenant: sem organization_id e sem RLS (mesmo modelo de country, V30).
CREATE TABLE IF NOT EXISTS porto_referencia (
    codigo text PRIMARY KEY,
    nome   text NOT NULL,
    pais   char(2) NOT NULL,
    modal  text NOT NULL,
    tipo   text NOT NULL,
    ativo  boolean NOT NULL DEFAULT true,
    CONSTRAINT ck_porto_referencia_tipo CHECK (tipo IN ('ORIGEM', 'DESTINO', 'AMBOS')),
    CONSTRAINT ck_porto_referencia_modal CHECK (modal IN ('MARITIMO', 'AEREO'))
);
CREATE INDEX IF NOT EXISTS idx_porto_referencia_pais ON porto_referencia (pais);
CREATE INDEX IF NOT EXISTS idx_porto_referencia_nome ON porto_referencia (nome);

INSERT INTO porto_referencia (codigo, nome, pais, modal, tipo) VALUES
('BRSSZ', 'Santos', 'BR', 'MARITIMO', 'ORIGEM'),
('BRPNG', 'Paranaguá', 'BR', 'MARITIMO', 'ORIGEM'),
('BRRIG', 'Rio Grande', 'BR', 'MARITIMO', 'ORIGEM'),
('BRITJ', 'Itajaí', 'BR', 'MARITIMO', 'ORIGEM'),
('BRNVT', 'Navegantes', 'BR', 'MARITIMO', 'ORIGEM'),
('BRSFS', 'São Francisco do Sul', 'BR', 'MARITIMO', 'ORIGEM'),
('BRVIX', 'Vitória', 'BR', 'MARITIMO', 'ORIGEM'),
('BRRIO', 'Rio de Janeiro', 'BR', 'MARITIMO', 'ORIGEM'),
('BRIGI', 'Itaguaí', 'BR', 'MARITIMO', 'ORIGEM'),
('BRSSA', 'Salvador', 'BR', 'MARITIMO', 'ORIGEM'),
('BRSUA', 'Suape', 'BR', 'MARITIMO', 'ORIGEM'),
('BRPEC', 'Pecém', 'BR', 'MARITIMO', 'ORIGEM'),
('BRITQ', 'Itaqui', 'BR', 'MARITIMO', 'ORIGEM'),
('BRVDC', 'Vila do Conde', 'BR', 'MARITIMO', 'ORIGEM'),
('BRMAO', 'Manaus', 'BR', 'MARITIMO', 'ORIGEM'),
('BRSTM', 'Santarém', 'BR', 'MARITIMO', 'ORIGEM'),
('BRGRU', 'Aeroporto de Guarulhos', 'BR', 'AEREO', 'ORIGEM'),
('BRVCP', 'Aeroporto de Viracopos', 'BR', 'AEREO', 'ORIGEM'),
('BRGIG', 'Aeroporto do Galeão', 'BR', 'AEREO', 'ORIGEM'),
('CNSHA', 'Xangai', 'CN', 'MARITIMO', 'DESTINO'),
('CNNGB', 'Ningbo', 'CN', 'MARITIMO', 'DESTINO'),
('CNTAO', 'Qingdao', 'CN', 'MARITIMO', 'DESTINO'),
('CNTSN', 'Tianjin', 'CN', 'MARITIMO', 'DESTINO'),
('NLRTM', 'Roterdã', 'NL', 'MARITIMO', 'DESTINO'),
('BEANR', 'Antuérpia', 'BE', 'MARITIMO', 'DESTINO'),
('DEHAM', 'Hamburgo', 'DE', 'MARITIMO', 'DESTINO'),
('ESVLC', 'Valência', 'ES', 'MARITIMO', 'DESTINO'),
('ESALG', 'Algeciras', 'ES', 'MARITIMO', 'DESTINO'),
('USHOU', 'Houston', 'US', 'MARITIMO', 'DESTINO'),
('USNYC', 'Nova York', 'US', 'MARITIMO', 'DESTINO'),
('USSAV', 'Savannah', 'US', 'MARITIMO', 'DESTINO'),
('USLAX', 'Los Angeles', 'US', 'MARITIMO', 'DESTINO'),
('JPYOK', 'Yokohama', 'JP', 'MARITIMO', 'DESTINO'),
('KRPUS', 'Busan', 'KR', 'MARITIMO', 'DESTINO'),
('SGSIN', 'Singapura', 'SG', 'MARITIMO', 'DESTINO'),
('AEJEA', 'Jebel Ali', 'AE', 'MARITIMO', 'DESTINO'),
('ARBUE', 'Buenos Aires', 'AR', 'MARITIMO', 'DESTINO'),
('PECLL', 'Callao', 'PE', 'MARITIMO', 'DESTINO'),
('CLSAI', 'San Antonio', 'CL', 'MARITIMO', 'DESTINO')
ON CONFLICT (codigo) DO NOTHING;

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT ON porto_referencia TO eip_app;
  END IF;
END $$;
