package com.kenvia.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Proves the rules are not vacuous: they must FAIL on deliberately broken fixture classes
 * (see {@code com.kenvia.archfixture}) and pass on a compliant one.
 */
class ArchitectureRulesSelfTest {

    private static final JavaClasses VIOLATING = new ClassFileImporter()
            .importPackages("com.kenvia.archfixture.violating");
    private static final JavaClasses COMPLIANT = new ClassFileImporter()
            .importPackages("com.kenvia.archfixture.compliant");

    @Test
    void coreImportingSpringFailsTheBuild() {
        assertThatThrownBy(() -> ArchitectureRules.CORE_IS_FRAMEWORK_FREE.check(VIOLATING))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("SpringAwareUseCase")
                .hasMessageContaining("org.springframework");
    }

    @Test
    void entrypointCallingDataproviderFailsTheBuild() {
        assertThatThrownBy(() -> ArchitectureRules.ENTRYPOINT_DOES_NOT_ACCESS_DATAPROVIDER.check(VIOLATING))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("LeakyController");
    }

    @Test
    void compliantCoreIsAccepted() {
        assertThatCode(() -> ArchitectureRules.CORE_IS_FRAMEWORK_FREE.check(COMPLIANT)).doesNotThrowAnyException();
        assertThatCode(() -> ArchitectureRules.ENTRYPOINT_DOES_NOT_ACCESS_DATAPROVIDER.check(COMPLIANT))
                .doesNotThrowAnyException();
    }
}
