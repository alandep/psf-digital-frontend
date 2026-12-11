package com.eip.modules.ai.domain.port.in;

import java.util.List;
import java.util.Map;

/**
 * "Preencher com IA" por texto livre: o usuario descreve o registro e a IA (Vertex AI, task CHAT, medida na
 * franquia) devolve valores so para os campos declarados. Cada valor e validado pelo tipo do campo; opcoes so
 * aceitam um item da lista. Sem IA (falha ou franquia esgotada), uma extracao local por padroes preenche o que for
 * identificavel (e-mail, telefone, datas, valores, percentuais e opcoes citadas no texto).
 */
public interface PreencherFormularioUseCase {

    enum Tipo { TEXTO, NUMERO, PERCENTUAL, DATA, EMAIL, TELEFONE, OPCAO }

    /** @param opcoes para OPCAO: valores aceitos (o rotulo exibido e o proprio valor). */
    record Campo(String nome, String rotulo, Tipo tipo, List<String> opcoes) {
        public static Campo de(String nome, String rotulo, Tipo tipo) {
            return new Campo(nome, rotulo, tipo, List.of());
        }
    }

    record Pedido(String formulario, List<Campo> campos, String texto) {
    }

    /** @param origem IA ou LOCAL; {@code valores} so contem campos validados. */
    record Resultado(String origem, Map<String, String> valores, List<String> avisos) {
    }

    Resultado preencher(Pedido pedido);

    /**
     * OCR (Gemini multimodal, docKind TRANSCRICAO, medido na franquia de OCR) do documento ja enviado ao storage e
     * preenchimento dos mesmos campos declarados a partir do texto lido. {@code pedido.texto()} e ignorado.
     *
     * @param storageUri URI do objeto no storage (gs://...) devolvida pelo upload
     * @return origem IA, LOCAL ou SEM_FRANQUIA/FALHA (OCR indisponivel) e o tipo de documento identificado em avisos
     */
    Resultado preencherPorDocumento(Pedido pedido, String storageUri, String mediaType);

    /**
     * Valida o arquivo (PDF/PNG/JPEG ate 15 MB pelo conteudo), grava no storage do Tenant e chama
     * {@link #preencherPorDocumento}. Arquivo invalido gera {@code CamposInvalidosException} no campo {@code file}.
     */
    Resultado preencherPorArquivo(Pedido pedido, String nomeArquivo, byte[] bytes);
}
