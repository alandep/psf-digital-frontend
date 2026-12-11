-- E-mails de contato exibidos no site público (Contato e canais de atendimento).
-- Substitui apenas os valores de exemplo da V15; um e-mail já configurado não é alterado.
UPDATE public_setting SET value = 'alan.francoprg@gmail.com', updated_at = now()
 WHERE key = 'COMMERCIAL_EMAIL' AND (value IS NULL OR value = '' OR value = 'comercial@eip.exemplo');
UPDATE public_setting SET value = 'alan.francoprg@gmail.com', updated_at = now()
 WHERE key = 'SUPPORT_EMAIL' AND (value IS NULL OR value = '' OR value = 'suporte@eip.exemplo');
