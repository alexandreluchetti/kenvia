package com.kenvia;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Lives in the root package {@code com.kenvia} so component, entity and repository scanning cover every module.
 */
@SpringBootApplication
public class KenviaApplication {

    public static void main(String[] args) {
        SpringApplication.run(KenviaApplication.class, args);
    }
}
