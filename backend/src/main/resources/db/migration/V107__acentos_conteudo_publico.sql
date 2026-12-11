-- Acentuação do conteúdo público semeado sem acentos (V13: itens do EIP Intelligence; V15: missão, visão e valores).
-- Cada UPDATE só altera o texto original, para não sobrescrever conteúdo editado depois pelo CMS.

UPDATE intelligence_item SET
  title = 'China anuncia revisão de habilitações para carne bovina',
  summary = 'Revisão pode afetar habilitações e embarques em trânsito.',
  sector = 'Frigoríficos',
  ai_analysis = 'Análise EIP: possível impacto em habilitações e embarques em trânsito.'
WHERE id = '00000000-0000-0000-0000-000000000d01'
  AND title = 'China anuncia revisao de habilitacoes para carne bovina';

UPDATE intelligence_item SET sector = 'Logística'
WHERE id = '00000000-0000-0000-0000-000000000d02' AND sector = 'Logistica';

UPDATE intelligence_item SET summary = 'Referência PTAX do Banco Central'
WHERE id = '00000000-0000-0000-0000-000000000d03' AND summary = 'Referencia PTAX do Banco Central';

UPDATE intelligence_item SET title = 'Demanda crescente por café nos EUA', commodity = 'Café'
WHERE id = '00000000-0000-0000-0000-000000000d04' AND title = 'Demanda crescente por cafe nos EUA';

UPDATE public_setting SET value =
  'Simplificar e integrar a operação de comércio exterior, conectando pessoas, processos, dados e inteligência para tornar as exportações mais eficientes, seguras e previsíveis.'
WHERE key = 'MISSION' AND value = 'Simplificar e integrar a operacao de comercio exterior...';

UPDATE public_setting SET value =
  'Ser uma plataforma brasileira de referência em inteligência e gestão integrada de exportações, conectando empresas ao comércio global por meio de tecnologia e inteligência artificial.'
WHERE key = 'VISION' AND value = 'Ser uma plataforma brasileira de referencia...';

UPDATE public_setting SET value = 'Confiança, Segurança, Inovação, Transparência, Eficiência, Inteligência, Foco no cliente'
WHERE key = 'VALUES' AND value = 'Confianca, Seguranca, Inovacao, Transparencia, Eficiencia, Inteligencia, Foco no cliente';
