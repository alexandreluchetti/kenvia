package com.kenvia.platform.entrypoint.startup;

import com.kenvia.platform.core.usecase.BootstrapPlatformAdminUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;

/** On startup, creates the first platform admin from environment credentials (if configured and none exists). */
public class PlatformAdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PlatformAdminBootstrapRunner.class);

    private final BootstrapPlatformAdminUseCase bootstrap;
    private final String email;
    private final String password;
    private final String name;

    public PlatformAdminBootstrapRunner(BootstrapPlatformAdminUseCase bootstrap, String email, String password,
                                        String name) {
        this.bootstrap = bootstrap;
        this.email = email;
        this.password = password;
        this.name = name;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            log.info("Platform admin bootstrap skipped (KENVIA_BOOTSTRAP_ADMIN_EMAIL/PASSWORD not set)");
            return;
        }
        bootstrap.execute(email, password, name).ifPresentOrElse(
                admin -> log.info("Platform admin created: {}", admin.email()),
                () -> log.debug("Platform admin already exists; bootstrap skipped"));
    }
}
