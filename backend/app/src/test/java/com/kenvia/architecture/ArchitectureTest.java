package com.kenvia.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Breaks the build when production code violates the architecture rules. */
@AnalyzeClasses(packages = "com.kenvia", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule coreIsFrameworkFree = ArchitectureRules.CORE_IS_FRAMEWORK_FREE;
    @ArchTest
    static final ArchRule coreDoesNotDependOnOuterLayers = ArchitectureRules.CORE_DOES_NOT_DEPEND_ON_OUTER_LAYERS;
    @ArchTest
    static final ArchRule entrypointDoesNotAccessDataprovider = ArchitectureRules.ENTRYPOINT_DOES_NOT_ACCESS_DATAPROVIDER;
    @ArchTest
    static final ArchRule dataproviderDoesNotAccessEntrypoint = ArchitectureRules.DATAPROVIDER_DOES_NOT_ACCESS_ENTRYPOINT;
    @ArchTest
    static final ArchRule entitiesLiveInDataprovider = ArchitectureRules.ENTITIES_LIVE_IN_DATAPROVIDER;
    @ArchTest
    static final ArchRule springConfigurationLivesInConfiguration = ArchitectureRules.SPRING_CONFIGURATION_LIVES_IN_CONFIGURATION;
    @ArchTest
    static final ArchRule modulesUseOnlyTheFourLayers = ArchitectureRules.MODULES_USE_ONLY_THE_FOUR_LAYERS;
    @ArchTest
    static final ArchRule platformApiIsPureJava = ArchitectureRules.PLATFORM_API_IS_PURE_JAVA;
    @ArchTest
    static final ArchRule platformKnowsNoNiche = ArchitectureRules.PLATFORM_KNOWS_NO_NICHE;
    @ArchTest
    static final ArchRule capabilitiesAreIndependent = ArchitectureRules.CAPABILITIES_ARE_INDEPENDENT;
    @ArchTest
    static final ArchRule verticalsTalkToPlatformOnlyViaApi = ArchitectureRules.VERTICALS_TALK_TO_PLATFORM_ONLY_VIA_API;
}
