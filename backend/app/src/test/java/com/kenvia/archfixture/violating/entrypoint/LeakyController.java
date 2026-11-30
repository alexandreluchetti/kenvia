package com.kenvia.archfixture.violating.entrypoint;

import com.kenvia.archfixture.violating.dataprovider.SomeRepository;

/** FIXTURE: deliberately calls dataprovider from entrypoint. Used only by ArchitectureRulesSelfTest. */
public class LeakyController {

    private final SomeRepository repository = new SomeRepository();

    public String handle() {
        return repository.load();
    }
}
