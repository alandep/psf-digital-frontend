package com.eip.modules.compliance.adapter.in.bff;

/**
 * Expressoes {@code @PreAuthorize} padronizadas da tela {@code compliance/licencas}. Uso:
 * {@code @PreAuthorize(ComplianceRbac.VIEW)}.
 *
 * <p>Decisao de RBAC: as concessoes sao calculadas em codigo por {@code AccessPolicyService}
 * (papel + modulo do plano), sem tabela de telas/acoes; por isso nao ha migration V60. Hoje a
 * decisao so distingue {@code view} das demais acoes (papeis somente leitura) e exige o modulo
 * {@code mod.compliance} (prefixo {@code compliance/}). As acoes {@code validate} e {@code export}
 * seguem a regra geral: permitidas a quem pode escrever; {@code export} nao e liberada a papeis
 * somente leitura.
 */
public final class ComplianceRbac {

    public static final String TELA = "compliance/licencas";

    public static final String VIEW = "@rbac.can('compliance/licencas','view')";
    public static final String CREATE = "@rbac.can('compliance/licencas','create')";
    public static final String EDIT = "@rbac.can('compliance/licencas','edit')";
    public static final String DELETE = "@rbac.can('compliance/licencas','delete')";
    public static final String VALIDATE = "@rbac.can('compliance/licencas','validate')";
    public static final String EXPORT = "@rbac.can('compliance/licencas','export')";

    private ComplianceRbac() {
    }
}
