package com.eip.modules.reference.application;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.reference.api.OrgaoReguladorPort;
import com.eip.modules.reference.domain.port.in.ConsultarReferenciasUseCase;
import com.eip.modules.reference.domain.port.out.PortoReferenciaPort;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/** Cadastros de referência: portos (banco) e listas estáticas do contrato. */
@Service
@RequiredArgsConstructor
public class ReferenciaService implements ConsultarReferenciasUseCase {

    static final List<ItemView> INCOTERMS = List.of(
            new ItemView("EXW", "Ex Works (na fábrica)"),
            new ItemView("FCA", "Free Carrier (transportador livre)"),
            new ItemView("CPT", "Carriage Paid To (transporte pago até)"),
            new ItemView("CIP", "Carriage and Insurance Paid To (transporte e seguro pagos até)"),
            new ItemView("DAP", "Delivered at Place (entregue no local)"),
            new ItemView("DPU", "Delivered at Place Unloaded (entregue no local descarregada)"),
            new ItemView("DDP", "Delivered Duty Paid (entregue com direitos pagos)"),
            new ItemView("FAS", "Free Alongside Ship (livre ao lado do navio)"),
            new ItemView("FOB", "Free on Board (livre a bordo)"),
            new ItemView("CFR", "Cost and Freight (custo e frete)"),
            new ItemView("CIF", "Cost, Insurance and Freight (custo, seguro e frete)"));

    static final List<ItemView> MODAIS = List.of(
            new ItemView("MARITIMO", "Marítimo"),
            new ItemView("AEREO", "Aéreo"),
            new ItemView("RODOVIARIO", "Rodoviário"),
            new ItemView("FERROVIARIO", "Ferroviário"),
            new ItemView("FLUVIAL", "Fluvial"),
            new ItemView("POSTAL", "Postal"),
            new ItemView("MULTIMODAL", "Multimodal"));

    static final List<ItemView> UNIDADES = List.of(
            new ItemView("TON", "Tonelada"),
            new ItemView("KG", "Quilograma"),
            new ItemView("SC60", "Saca de 60 kg"),
            new ItemView("UN", "Unidade"),
            new ItemView("L", "Litro"),
            new ItemView("M3", "Metro cúbico"),
            new ItemView("CX", "Caixa"),
            new ItemView("FD", "Fardo"));

    static final List<ItemView> MOEDAS = List.of(
            new ItemView("USD", "Dólar americano"),
            new ItemView("EUR", "Euro"),
            new ItemView("BRL", "Real brasileiro"),
            new ItemView("CNY", "Yuan chinês"),
            new ItemView("GBP", "Libra esterlina"),
            new ItemView("JPY", "Iene japonês"));

    private final PortoReferenciaPort portos;
    private final OrgaoReguladorPort orgaos;

    @Override
    @Transactional(readOnly = true)
    public List<RefOptionView> orgaosReguladores() {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        return orgaos.listar(org).stream()
                .map(o -> new RefOptionView(o.id().toString(), o.nome(), o.sigla(), o.paisCodigo()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PortoView> portos(String tipo, String pais, String q) {
        String t = blankToNull(tipo);
        if (t != null) {
            t = t.toUpperCase(Locale.ROOT);
            if (!t.equals("ORIGEM") && !t.equals("DESTINO")) {
                throw new IllegalArgumentException("tipo deve ser ORIGEM ou DESTINO");
            }
        }
        List<PortoView> all = new ArrayList<>(portos.globais(t));
        all.addAll(portos.daOrganizacao());
        return filtrar(all, pais, q);
    }

    /** Dedup por código (referência prevalece), filtro por país e busca sem acento; ordena por nome. */
    static List<PortoView> filtrar(List<PortoView> all, String pais, String q) {
        String p = blankToNull(pais);
        String needle = blankToNull(q) == null ? null : normalizar(q);
        Map<String, PortoView> byCodigo = new LinkedHashMap<>();
        for (PortoView v : all) {
            if (p != null && (v.pais() == null || !v.pais().equalsIgnoreCase(p))) {
                continue;
            }
            if (needle != null && !normalizar(v.nome()).contains(needle)
                    && !normalizar(v.codigo()).contains(needle)) {
                continue;
            }
            byCodigo.putIfAbsent(v.codigo().toUpperCase(Locale.ROOT), v);
        }
        return byCodigo.values().stream()
                .sorted(Comparator.comparing((PortoView v) -> normalizar(v.nome())))
                .toList();
    }

    static String normalizar(String s) {
        if (s == null) {
            return "";
        }
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    @Override
    public List<ItemView> incoterms() {
        return INCOTERMS;
    }

    @Override
    public List<ItemView> modais() {
        return MODAIS;
    }

    @Override
    public List<ItemView> unidades() {
        return UNIDADES;
    }

    @Override
    public List<ItemView> moedas() {
        return MOEDAS;
    }
}
