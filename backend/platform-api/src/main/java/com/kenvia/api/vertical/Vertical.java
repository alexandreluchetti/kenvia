package com.kenvia.api.vertical;

import com.kenvia.api.event.DomainEvent;
import com.kenvia.api.tenant.TenantContext;

import java.util.List;

/**
 * A business niche ("vertical") plugged into the platform. Each vertical module provides one
 * implementation, registered as a Spring bean and discovered automatically by the platform.
 * The tenant record says which vertical it uses (by {@link #id()}).
 */
public interface Vertical {

    /** Stable identifier stored on the tenant, e.g. {@code "restaurant"}. */
    String id();

    /** Attendant personality and rules for the customer-facing agent. */
    String systemPrompt(TenantContext ctx);

    /** Tools exposed to the LLM while serving customers. */
    List<ToolDefinition> customerTools();

    /**
     * Personality and rules of the administrative agent, used when one of the tenant's administrator numbers
     * talks to the bot (e.g. to update the menu of the day).
     */
    String adminSystemPrompt(TenantContext ctx);

    /** Tools exposed to the LLM when a tenant administrator talks to the bot. */
    List<ToolDefinition> adminTools();

    /** Type of the vertical specific configuration persisted as JSONB on the tenant. */
    Class<?> configType();

    /**
     * Reacts to a domain event of one of the vertical's tenants (e.g. payment confirmed, order status changed),
     * typically to notify the customer or the staff. Called by the platform inside the tenant's scope, after the
     * event's transaction committed. Default: ignores every event.
     */
    default void onEvent(DomainEvent event) {
    }
}
