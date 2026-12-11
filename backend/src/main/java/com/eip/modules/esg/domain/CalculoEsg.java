package com.eip.modules.esg.domain;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Metodologia ESG por operacao (docs/esg-contract.md), deterministica e auditavel:
 * <ul>
 * <li><b>Massa</b> (kg): peso liquido do packing list; senao peso bruto do BL; senao quantidade do embarque ou dos
 * itens convertida (t, kg, saca de 60 kg). Sem massa: pegada "sem dados".</li>
 * <li><b>Producao</b>: massa x fator kg CO2e/kg por capitulo/posicao NCM (medianas globais de Poore &amp; Nemecek,
 * Science 2018). NCM desconhecido usa fator generico 1,0 e marca a estimativa.</li>
 * <li><b>Transporte</b>: toneladas x distancia tipica Brasil-destino (km, por regiao) x fator do modal (GLEC Framework
 * v3: maritimo 0,016; aereo 0,602; rodoviario 0,062; ferroviario 0,022 kg CO2e/t.km).</li>
 * <li><b>Rastreabilidade</b>: invoice, packing list, BL e certificado de exportacao vinculados (4 de 4 = completa).</li>
 * <li><b>Score</b> 0-100: rastreabilidade 40 + certificacoes ESG validas 30 (1 = 20, 2+ = 30) + intensidade de
 * carbono 30. Rating A (80+), B (65+), C (50+), D (35+), E.</li>
 * </ul>
 */
public final class CalculoEsg {

    /** Fatores kg CO2e por kg de produto, por prefixo NCM (o prefixo mais longo vence). */
    static final Map<String, Double> FATOR_PRODUCAO = new LinkedHashMap<>();

    static {
        FATOR_PRODUCAO.put("0201", 60.0);   // carne bovina fresca
        FATOR_PRODUCAO.put("0202", 60.0);   // carne bovina congelada
        FATOR_PRODUCAO.put("0203", 7.2);    // suina
        FATOR_PRODUCAO.put("0207", 6.1);    // aves
        FATOR_PRODUCAO.put("02", 7.0);
        FATOR_PRODUCAO.put("03", 5.4);      // pescados
        FATOR_PRODUCAO.put("04", 3.2);      // lacteos
        FATOR_PRODUCAO.put("08", 0.7);      // frutas
        FATOR_PRODUCAO.put("0901", 16.5);   // cafe
        FATOR_PRODUCAO.put("1001", 1.4);    // trigo
        FATOR_PRODUCAO.put("1005", 1.7);    // milho
        FATOR_PRODUCAO.put("1006", 4.5);    // arroz
        FATOR_PRODUCAO.put("10", 1.5);
        FATOR_PRODUCAO.put("1201", 0.9);    // soja em graos
        FATOR_PRODUCAO.put("12", 1.0);
        FATOR_PRODUCAO.put("15", 3.0);      // oleos
        FATOR_PRODUCAO.put("1701", 1.8);    // acucar de cana
        FATOR_PRODUCAO.put("1801", 18.7);   // cacau
        FATOR_PRODUCAO.put("2009", 1.0);    // sucos
        FATOR_PRODUCAO.put("2207", 0.8);    // etanol
        FATOR_PRODUCAO.put("2304", 0.6);    // farelo de soja
        FATOR_PRODUCAO.put("24", 1.5);      // tabaco
        FATOR_PRODUCAO.put("2601", 0.03);   // minerio de ferro
        FATOR_PRODUCAO.put("47", 0.6);      // celulose
        FATOR_PRODUCAO.put("52", 1.8);      // algodao
    }

    static final double FATOR_GENERICO = 1.0;

    /** Distancia tipica de navegacao (km) a partir dos portos do Sudeste/Sul do Brasil. */
    static final Map<String, Integer> DISTANCIA_REGIAO = Map.of("ASIA_LESTE", 20_000, "ASIA_SUL", 15_500,
            "ORIENTE_MEDIO", 13_500, "EUROPA", 10_000, "AMERICA_NORTE", 9_500, "AFRICA", 7_000, "AMERICA_SUL", 3_000,
            "OCEANIA", 14_500, "OUTRO", 12_000);

    private static final Set<String> ASIA_LESTE = Set.of("CN", "JP", "KR", "TW", "HK", "VN", "TH", "MY", "SG", "ID", "PH",
            "KH", "MO", "MN");
    private static final Set<String> ASIA_SUL = Set.of("IN", "BD", "PK", "LK", "NP");
    private static final Set<String> ORIENTE_MEDIO = Set.of("SA", "AE", "QA", "KW", "OM", "BH", "IR", "IQ", "IL", "JO",
            "LB", "TR", "YE", "EG");
    private static final Set<String> EUROPA = Set.of("DE", "NL", "BE", "FR", "ES", "PT", "IT", "GB", "IE", "CH", "AT",
            "PL", "SE", "NO", "DK", "FI", "GR", "RO", "RU", "UA", "CZ", "HU", "SK", "SI", "HR", "BG", "LT", "LV", "EE");
    private static final Set<String> AMERICA_NORTE = Set.of("US", "CA", "MX", "CU", "DO", "PA", "CR", "GT", "HN", "SV",
            "NI", "JM", "PR", "HT", "TT", "BS");
    private static final Set<String> AMERICA_SUL = Set.of("AR", "UY", "PY", "CL", "BO", "PE", "CO", "EC", "VE", "GY", "SR");
    private static final Set<String> AFRICA = Set.of("ZA", "NG", "AO", "MZ", "KE", "GH", "SN", "CI", "MA", "DZ", "TN",
            "LY", "TZ", "CM", "ET", "SD", "CD", "CG", "GA", "TG", "BJ", "MR", "NA", "MU", "MG", "CV", "GN", "LR", "SL");
    private static final Set<String> OCEANIA = Set.of("AU", "NZ", "PG", "FJ");

    private CalculoEsg() {
    }

    public record Pegada(Double massaKg, String fonteMassa, Double producaoKg, Double transporteKg, Double totalKg,
            boolean fatorGenerico, String regiao, int distanciaKm) {
    }

    public static String regiao(String pais) {
        String p = pais == null ? "" : pais.toUpperCase(Locale.ROOT);
        if (ASIA_LESTE.contains(p)) {
            return "ASIA_LESTE";
        }
        if (ASIA_SUL.contains(p)) {
            return "ASIA_SUL";
        }
        if (ORIENTE_MEDIO.contains(p)) {
            return "ORIENTE_MEDIO";
        }
        if (EUROPA.contains(p)) {
            return "EUROPA";
        }
        if (AMERICA_NORTE.contains(p)) {
            return "AMERICA_NORTE";
        }
        if (AMERICA_SUL.contains(p)) {
            return "AMERICA_SUL";
        }
        if (OCEANIA.contains(p)) {
            return "OCEANIA";
        }
        return AFRICA.contains(p) ? "AFRICA" : "OUTRO";
    }

    /** Fator por modal em kg CO2e/t.km (modal desconhecido = maritimo, o caso dominante na exportacao brasileira). */
    public static double fatorModal(String modal) {
        String m = modal == null ? "" : modal.toUpperCase(Locale.ROOT);
        if (m.startsWith("AER")) {
            return 0.602;
        }
        if (m.startsWith("ROD")) {
            return 0.062;
        }
        if (m.startsWith("FER")) {
            return 0.022;
        }
        return 0.016;
    }

    public static Object[] fatorProducao(String ncm) {
        String n = ncm == null ? "" : ncm.replaceAll("\\D", "");
        String melhor = null;
        for (String k : FATOR_PRODUCAO.keySet()) {
            if (n.startsWith(k) && (melhor == null || k.length() > melhor.length())) {
                melhor = k;
            }
        }
        return melhor == null ? new Object[] {FATOR_GENERICO, true} : new Object[] {FATOR_PRODUCAO.get(melhor), false};
    }

    /** Converte quantidade para kg; {@code null} se a unidade nao for de massa. */
    public static Double kg(BigDecimal qtd, String unidade) {
        if (qtd == null || qtd.signum() <= 0) {
            return null;
        }
        String u = unidade == null ? "" : unidade.trim().toUpperCase(Locale.ROOT);
        return switch (u) {
            case "T", "TON", "TONS", "MT", "TONELADA", "TONELADAS", "TNE" -> qtd.doubleValue() * 1000;
            case "KG", "KGS", "QUILO", "QUILOS", "KGM" -> qtd.doubleValue();
            case "SC", "SACA", "SACAS", "SC60" -> qtd.doubleValue() * 60;
            case "G" -> qtd.doubleValue() / 1000;
            default -> null;
        };
    }

    public static Pegada pegada(EsgPort.Operacao o) {
        Double massa = null;
        String fonte = null;
        if (o.pesoPackingKg() != null && o.pesoPackingKg().signum() > 0) {
            massa = o.pesoPackingKg().doubleValue();
            fonte = "PACKING_LIST";
        } else if (o.pesoBlKg() != null && o.pesoBlKg().signum() > 0) {
            massa = o.pesoBlKg().doubleValue();
            fonte = "BL";
        } else if (kg(o.quantidadeEmbarque(), o.unidadeEmbarque()) != null) {
            massa = kg(o.quantidadeEmbarque(), o.unidadeEmbarque());
            fonte = "EMBARQUE";
        } else if (kg(o.quantidadeItens(), o.unidadeItens()) != null) {
            massa = kg(o.quantidadeItens(), o.unidadeItens());
            fonte = "ITENS";
        }
        String regiao = regiao(o.destinoCodigo());
        int dist = DISTANCIA_REGIAO.get(regiao);
        Object[] fp = fatorProducao(o.ncm());
        if (massa == null) {
            return new Pegada(null, null, null, null, null, (Boolean) fp[1], regiao, dist);
        }
        double prod = massa * (Double) fp[0];
        double transp = (massa / 1000.0) * dist * fatorModal(o.modal());
        return new Pegada(massa, fonte, arred(prod), arred(transp), arred(prod + transp), (Boolean) fp[1], regiao, dist);
    }

    public static int itensRastreabilidade(EsgPort.Operacao o) {
        return (o.temInvoice() ? 1 : 0) + (o.temPackingList() ? 1 : 0) + (o.temBl() ? 1 : 0) + (o.temCertificado() ? 1 : 0);
    }

    public static String rastreabilidade(int itens) {
        return itens == 4 ? "COMPLETA" : itens == 0 ? "NAO_RASTREADA" : "PARCIAL";
    }

    public static int score(int itensRastreio, int certificacoesValidas, Pegada p) {
        int s = itensRastreio * 10;
        s += certificacoesValidas >= 2 ? 30 : certificacoesValidas == 1 ? 20 : 0;
        if (p.totalKg() != null && p.massaKg() != null && p.massaKg() > 0) {
            double intensidade = p.totalKg() / p.massaKg();
            s += intensidade <= 0.5 ? 30 : intensidade <= 1.5 ? 22 : intensidade <= 3 ? 15 : intensidade <= 10 ? 8 : 0;
        }
        return Math.min(100, s);
    }

    public static String rating(int score) {
        return score >= 80 ? "A" : score >= 65 ? "B" : score >= 50 ? "C" : score >= 35 ? "D" : "E";
    }

    private static double arred(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
