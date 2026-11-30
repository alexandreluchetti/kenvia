package com.kenvia.archfixture.compliant.entrypoint;

import com.kenvia.archfixture.compliant.core.PureUseCase;

/** FIXTURE: entrypoint that only calls a use case. Used only by ArchitectureRulesSelfTest. */
public class GoodController {

    private final PureUseCase useCase = new PureUseCase();

    public String handle() {
        return useCase.currentTenant().toString();
    }
}
