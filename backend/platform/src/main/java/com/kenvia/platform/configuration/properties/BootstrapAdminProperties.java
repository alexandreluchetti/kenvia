package com.kenvia.platform.configuration.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** First platform admin, created on startup when none exists. Leave empty to skip. */
@ConfigurationProperties("kenvia.bootstrap.admin")
public record BootstrapAdminProperties(String email, String password,
                                       @DefaultValue("Administrador Kenvia") String name) {
}
