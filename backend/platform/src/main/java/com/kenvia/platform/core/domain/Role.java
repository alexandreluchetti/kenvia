package com.kenvia.platform.core.domain;

public enum Role {
    /** Operates the SaaS itself; not bound to any tenant. */
    PLATFORM_ADMIN,
    /** Owner of a tenant (business). */
    TENANT_OWNER,
    /** Staff member of a tenant (attendant). */
    TENANT_ATTENDANT;

    public boolean isTenantScoped() {
        return this != PLATFORM_ADMIN;
    }
}
