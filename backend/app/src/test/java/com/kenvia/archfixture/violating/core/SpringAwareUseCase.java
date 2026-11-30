package com.kenvia.archfixture.violating.core;

import org.springframework.context.ApplicationContext;
import org.springframework.lang.NonNull;

/**
 * FIXTURE: deliberately violates "core is framework free" (imports and annotates with Spring).
 * Used only by ArchitectureRulesSelfTest. Intentionally not a stereotype (@Service) so that the
 * application's component scan, which also sees test classes, does not register it as a bean.
 */
public class SpringAwareUseCase {

    private final ApplicationContext context;

    public SpringAwareUseCase(ApplicationContext context) {
        this.context = context;
    }

    @NonNull
    public String name() {
        return String.valueOf(context.getId());
    }
}
