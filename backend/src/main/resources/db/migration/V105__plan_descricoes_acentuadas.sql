-- Descrições dos planos com acentuação correta (o seed da V6 gravou sem acentos e aparece assim no site e na
-- página de preços). Só altera o texto original, para não sobrescrever uma descrição editada depois.
UPDATE plan SET description = 'Para empresas iniciando ou com menor volume de exportações.'
 WHERE code = 'START' AND description = 'Para empresas iniciando ou com menor volume de exportacoes.';
UPDATE plan SET description = 'Para o exportador recorrente que precisa de automação e IA avançada.'
 WHERE code = 'BUSINESS' AND description = 'Para o exportador recorrente que precisa de automacao e IA avancada.';
UPDATE plan SET description = 'Para operações mais complexas que exigem API e compliance avançado.'
 WHERE code = 'PRO' AND description = 'Para operacoes mais complexas que exigem API e compliance avancado.';
UPDATE plan SET description = 'Para grupos e grandes operações que precisam de condições sob medida.'
 WHERE code = 'ENTERPRISE' AND description = 'A partir de R$ 6.990/mes';
