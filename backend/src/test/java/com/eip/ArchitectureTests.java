package com.eip;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import java.util.List;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.freeze.FreezingArchRule;

/**
 * ArchUnit guardrails enforcing the hexagonal boundaries every module follows:
 * a pure domain core, an application layer of use cases, and adapters at the
 * edges. Rules are intentionally few and strong.
 */
@AnalyzeClasses(packages = "com.eip")
class ArchitectureTests {

    private static final List<String> GUARDED_MODULES = List.of("customs", "reference", "integration", "compliance");

    private static final List<String> COMPLIANCE_GUARDED_MODULES =
            List.of("customs", "export", "reference", "integration", "document", "finance");

    private static final List<String> BI_GUARDED_MODULES =
            List.of("export", "logistics", "finance", "integration", "compliance");

    /**
     * Domain purity: module domain code must not know about the Spring framework.
     * Keeps the core free of infrastructure concerns and trivially unit-testable.
     */
    @ArchTest
    static final ArchRule domainIsFreeOfSpring = noClasses()
            .that().resideInAPackage("..modules..domain..")
            // package-info so carrega metadados do Modulith (@NamedInterface), sem acoplamento de codigo.
            .and().doNotHaveSimpleName("package-info")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..")
            .because("domain code must stay framework-agnostic");

    /**
     * Domain purity: module domain code must not depend on JPA/persistence APIs.
     * Persistence details belong to outbound adapters, not the model.
     */
    @ArchTest
    static final ArchRule domainIsFreeOfPersistence = noClasses()
            .that().resideInAPackage("..modules..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("jakarta.persistence..")
            .because("persistence mapping belongs to adapters, not the domain");

    /**
     * Dependency direction: the application layer must not depend on adapters.
     * Application talks to the outside world through ports; adapters implement
     * or drive those ports, never the reverse.
     *
     * <p>Frozen ({@link FreezingArchRule}): violations that already existed when the
     * rule was baselined are recorded in {@code src/test/resources/archunit_store}
     * and tolerated as known technical debt; any NEW violation fails the build, and
     * fixed ones are removed from the store automatically. Do not regenerate the
     * store to silence a new violation; fix the dependency instead.
     */
    @ArchTest
    static final ArchRule applicationDoesNotDependOnAdapters = FreezingArchRule.freeze(noClasses()
            .that().resideInAPackage("..modules..application..")
            .should().dependOnClassesThat().resideInAPackage("..modules..adapter..")
            .because("adapters must not be referenced by the application layer"));

    /**
     * Module boundary: {@code logistics} may reach customs, reference, integration
     * and compliance only through their published {@code api} ports (named
     * interfaces), never through internal classes (Requirement 27.4).
     */
    @ArchTest
    static final ArchRule logisticsUsesOtherModulesOnlyThroughApiPorts = noClasses()
            .that().resideInAPackage("com.eip.modules.logistics..")
            .should().dependOnClassesThat(DescribedPredicate.describe(
                    "reside in an internal (non-api) package of customs, reference, integration or compliance",
                    (JavaClass target) -> {
                        String pkg = target.getPackageName();
                        boolean guarded = false;
                        for (String module : GUARDED_MODULES) {
                            String base = "com.eip.modules." + module;
                            if (pkg.equals(base) || pkg.startsWith(base + ".")) {
                                guarded = true;
                                break;
                            }
                        }
                        return guarded && !pkg.matches("com\\.eip\\.modules\\.[a-z]+\\.api(\\..*)?");
                    }))
            .because("logistics must depend on other modules only through their api named interfaces");

    /**
     * Module boundary: {@code compliance} may reach customs, export, reference, integration,
     * document and finance only through their published {@code api} ports (named interfaces), never through
     * internal classes (Requirement 28.8).
     */
    @ArchTest
    static final ArchRule complianceUsesOtherModulesOnlyThroughApiPorts = noClasses()
            .that().resideInAPackage("com.eip.modules.compliance..")
            .should().dependOnClassesThat(DescribedPredicate.describe(
                    "reside in an internal (non-api) package of customs, export, reference, integration, document or finance",
                    (JavaClass target) -> {
                        String pkg = target.getPackageName();
                        boolean guarded = false;
                        for (String module : COMPLIANCE_GUARDED_MODULES) {
                            String base = "com.eip.modules." + module;
                            if (pkg.equals(base) || pkg.startsWith(base + ".")) {
                                guarded = true;
                                break;
                            }
                        }
                        return guarded && !pkg.matches("com\\.eip\\.modules\\.[a-z]+\\.api(\\..*)?");
                    }))
            .because("compliance must depend on other modules only through their api named interfaces");

    /**
     * Module boundary: {@code bi} may reach export, logistics, finance, integration and
     * compliance only through their published {@code api} ports (named interfaces), never
     * through internal classes (Requirement 27.6, 27.7).
     */
    @ArchTest
    static final ArchRule biUsesOtherModulesOnlyThroughApiPorts = noClasses()
            .that().resideInAPackage("com.eip.modules.bi..")
            .should().dependOnClassesThat(DescribedPredicate.describe(
                    "reside in an internal (non-api) package of export, logistics, finance, integration or compliance",
                    (JavaClass target) -> {
                        String pkg = target.getPackageName();
                        boolean guarded = false;
                        for (String module : BI_GUARDED_MODULES) {
                            String base = "com.eip.modules." + module;
                            if (pkg.equals(base) || pkg.startsWith(base + ".")) {
                                guarded = true;
                                break;
                            }
                        }
                        return guarded && !pkg.matches("com\\.eip\\.modules\\.[a-z]+\\.api(\\..*)?");
                    }))
            .because("bi must depend on other modules only through their api named interfaces");
}
