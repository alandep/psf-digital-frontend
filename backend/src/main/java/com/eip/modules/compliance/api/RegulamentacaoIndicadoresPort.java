package com.eip.modules.compliance.api;

/**
 * Public API of the compliance module: indicadores de regulamentacoes calculados pelo Motor_Regulatorio (Formulas
 * R1 e R2) para o modulo bi e o dashboard principal. O Tenant vem do contexto da requisicao e a Data_Consulta vem
 * do relogio injetado na borda da requisicao.
 *
 * @param regulamentacoesAtivas   regulamentacoes com status efetivo ATIVA e vigentes na Data_Consulta
 * @param naoConformidades        pares (exportacao nao concluida, exigencia obrigatoria sem cobertura vigente)
 * @param riscosCriticos          regulamentacoes ativas com criticidade CRITICA
 * @param obrigacoesProxVencimento licencas, certificados e regulamentacoes vencendo na janela de 30 dias
 */
public interface RegulamentacaoIndicadoresPort {

    record Indicadores(long regulamentacoesAtivas, long naoConformidades, long riscosCriticos,
            long obrigacoesProxVencimento) {
    }

    Indicadores indicadores();
}
