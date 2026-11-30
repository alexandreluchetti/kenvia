package com.kenvia.architecture;

import com.tngtech.archunit.lang.ArchRule;
import jakarta.persistence.Entity;
import org.springframework.context.annotation.Configuration;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Clean Architecture and module boundary rules. Applied to production classes by {@link ArchitectureTest}
 * and proven to actually fail by {@link ArchitectureRulesSelfTest}.
 */
public final class ArchitectureRules {

    private ArchitectureRules() {
    }

    /** core = pure Java: only the JDK, other core classes and the platform-api contracts. */
    public static final ArchRule CORE_IS_FRAMEWORK_FREE = classes()
            .that().resideInAPackage("com.kenvia..core..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "com.kenvia..core..", "com.kenvia.api..")
            .as("core must be pure Java (no Spring, JPA, Kafka or external SDKs)")
            .allowEmptyShould(true);

    public static final ArchRule CORE_DOES_NOT_DEPEND_ON_OUTER_LAYERS = noClasses()
            .that().resideInAPackage("com.kenvia..core..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.kenvia..configuration..", "com.kenvia..entrypoint..", "com.kenvia..dataprovider..")
            .as("core must not depend on configuration, entrypoint or dataprovider")
            .allowEmptyShould(true);

    public static final ArchRule ENTRYPOINT_DOES_NOT_ACCESS_DATAPROVIDER = noClasses()
            .that().resideInAPackage("com.kenvia..entrypoint..")
            .should().dependOnClassesThat().resideInAPackage("com.kenvia..dataprovider..")
            .as("entrypoint must call use cases only, never dataprovider")
            .allowEmptyShould(true);

    public static final ArchRule DATAPROVIDER_DOES_NOT_ACCESS_ENTRYPOINT = noClasses()
            .that().resideInAPackage("com.kenvia..dataprovider..")
            .should().dependOnClassesThat().resideInAPackage("com.kenvia..entrypoint..")
            .as("dataprovider must not depend on entrypoint")
            .allowEmptyShould(true);

    public static final ArchRule ENTITIES_LIVE_IN_DATAPROVIDER = classes()
            .that().areAnnotatedWith(Entity.class)
            .should().resideInAPackage("com.kenvia..dataprovider..")
            .as("JPA entities belong to dataprovider (separate from domain entities)")
            .allowEmptyShould(true);

    public static final ArchRule SPRING_CONFIGURATION_LIVES_IN_CONFIGURATION = classes()
            .that().areAnnotatedWith(Configuration.class)
            .should().resideInAPackage("com.kenvia..configuration..")
            .as("@Configuration classes belong to the configuration package")
            .allowEmptyShould(true);

    public static final ArchRule MODULES_USE_ONLY_THE_FOUR_LAYERS = classes()
            .that().resideInAnyPackage("com.kenvia.platform..", "com.kenvia.capabilities..", "com.kenvia.vertical..")
            .should().resideInAnyPackage("com.kenvia..configuration..", "com.kenvia..core..",
                    "com.kenvia..entrypoint..", "com.kenvia..dataprovider..")
            .as("business modules only have configuration, core, entrypoint and dataprovider packages")
            .allowEmptyShould(true);

    public static final ArchRule PLATFORM_API_IS_PURE_JAVA = classes()
            .that().resideInAPackage("com.kenvia.api..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "com.kenvia.api..")
            .as("platform-api contains pure Java contracts only")
            .allowEmptyShould(true);

    public static final ArchRule PLATFORM_KNOWS_NO_NICHE = noClasses()
            .that().resideInAPackage("com.kenvia.platform..")
            .should().dependOnClassesThat().resideInAnyPackage("com.kenvia.capabilities..", "com.kenvia.vertical..")
            .as("platform never depends on capabilities or verticals")
            .allowEmptyShould(true);

    public static final ArchRule CAPABILITIES_ARE_INDEPENDENT = noClasses()
            .that().resideInAPackage("com.kenvia.capabilities..")
            .should().dependOnClassesThat().resideInAnyPackage("com.kenvia.platform..", "com.kenvia.vertical..")
            .as("capabilities depend only on platform-api")
            .allowEmptyShould(true);

    public static final ArchRule VERTICALS_TALK_TO_PLATFORM_ONLY_VIA_API = noClasses()
            .that().resideInAPackage("com.kenvia.vertical..")
            .should().dependOnClassesThat().resideInAPackage("com.kenvia.platform..")
            .as("verticals reach the platform only through platform-api interfaces and events")
            .allowEmptyShould(true);
}
