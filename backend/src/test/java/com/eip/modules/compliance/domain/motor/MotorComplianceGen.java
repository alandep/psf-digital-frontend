package com.eip.modules.compliance.domain.motor;

import com.eip.modules.compliance.domain.motor.MotorCompliance.EntradaExportacao;
import com.eip.modules.compliance.domain.motor.MotorCompliance.EntradaLicenca;
import com.eip.modules.compliance.domain.motor.MotorCompliance.ExigenciaPais;
import com.eip.modules.compliance.domain.motor.MotorCompliance.RestricaoRegulatoria;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Severidade;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusLicenca;
import com.eip.modules.compliance.domain.motor.MotorCompliance.TipoRestricao;
import java.time.LocalDate;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;

/** Shared jqwik generators for the Motor_Compliance property tests. */
final class MotorComplianceGen {

    static final LocalDate BASE = LocalDate.of(2024, 1, 1);

    private MotorComplianceGen() {
    }

    static Arbitrary<LocalDate> datas() {
        return Arbitraries.integers().between(0, 120).map(BASE::plusDays);
    }

    static Arbitrary<LocalDate> datasOpcionais() {
        return datas().injectNull(0.15);
    }

    static Arbitrary<StatusLicenca> status() {
        return Arbitraries.of(StatusLicenca.class);
    }

    static Arbitrary<String> textoOpcional() {
        return Arbitraries.of("ACME", "Soja", "CN", "MAPA", "", " ").injectNull(0.1);
    }

    static Arbitrary<ExigenciaPais> exigencias() {
        return Combinators.combine(Arbitraries.integers().between(1, 99), Arbitraries.of(true, false),
                Arbitraries.of(true, false)).as((i, o, c) -> new ExigenciaPais("EX-" + i, o, c));
    }

    static Arbitrary<RestricaoRegulatoria> restricoes() {
        return Combinators.combine(Arbitraries.integers().between(1, 99), Arbitraries.of(TipoRestricao.class),
                Arbitraries.of(Severidade.class), datasOpcionais(), datasOpcionais())
                .as((i, t, s, d, a) -> new RestricaoRegulatoria("RS-" + i, t, s, d, a));
    }

    static Arbitrary<EntradaLicenca> licencas() {
        Arbitrary<EntradaLicenca> parte1 = Combinators.combine(
                Arbitraries.integers().between(1, 99), status(), datasOpcionais(), datasOpcionais(),
                textoOpcional(), textoOpcional())
                .as((i, st, em, va, emp, prod) -> new Object[] {"LC-" + i, st, em, va, emp, prod})
                .flatMap(a -> Combinators.combine(textoOpcional(), textoOpcional(),
                        Arbitraries.integers().between(0, 3),
                        exigencias().list().ofMaxSize(3), restricoes().list().ofMaxSize(3),
                        Arbitraries.of(true, false), Arbitraries.of("Vigente", "Ativo", "Vencido", "Suspensa", ""))
                        .as((pais, org, docs, ex, rs, integ, so) -> new EntradaLicenca((String) a[0],
                                (StatusLicenca) a[1], (LocalDate) a[2], (LocalDate) a[3], (String) a[4],
                                (String) a[5], pais, org, docs, ex, rs, integ, so)));
        return parte1;
    }

    static Arbitrary<EntradaExportacao> exportacoes() {
        return Combinators.combine(licencas().list().ofMaxSize(3), exigencias().list().ofMaxSize(3),
                restricoes().list().ofMaxSize(3), Arbitraries.of(true, false).injectNull(0.3))
                .as((l, ex, rs, due) -> new EntradaExportacao("EXP-1", l, ex, rs, due));
    }
}
