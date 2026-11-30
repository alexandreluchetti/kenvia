package com.kenvia.api.tenant;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Holds the data-access scope of the current thread.
 *
 * <p>The scope is read by the persistence layer every time a database connection is borrowed from the
 * pool and pushed to PostgreSQL as session settings ({@code app.tenant_id} / {@code app.bypass_rls}),
 * which Row-Level Security policies use to filter rows. Therefore the scope must be set <b>before</b>
 * a transaction (and thus a connection) is opened.</p>
 *
 * <ul>
 *     <li>{@link TenantScope}: only rows of that tenant are visible/writable.</li>
 *     <li>{@link SystemScope}: RLS bypass for platform operations (login, platform admin). Use sparingly.</li>
 *     <li>no scope: no tenant rows are visible at all (fail closed).</li>
 * </ul>
 */
public final class TenantContextHolder {

    public sealed interface Scope permits TenantScope, SystemScope {
    }

    public record TenantScope(UUID tenantId) implements Scope {
        public TenantScope {
            Objects.requireNonNull(tenantId, "tenantId");
        }
    }

    public record SystemScope() implements Scope {
    }

    private static final SystemScope SYSTEM = new SystemScope();
    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    private TenantContextHolder() {
    }

    public static Optional<Scope> currentScope() {
        return Optional.ofNullable(CURRENT.get());
    }

    public static Optional<UUID> currentTenantId() {
        return CURRENT.get() instanceof TenantScope(UUID tenantId) ? Optional.of(tenantId) : Optional.empty();
    }

    public static boolean isSystemScope() {
        return CURRENT.get() instanceof SystemScope;
    }

    public static void setTenant(UUID tenantId) {
        CURRENT.set(new TenantScope(tenantId));
    }

    public static void setSystem() {
        CURRENT.set(SYSTEM);
    }

    public static void clear() {
        CURRENT.remove();
    }

    public static <T> T callInTenant(UUID tenantId, Supplier<T> action) {
        return callWithScope(new TenantScope(tenantId), action);
    }

    public static void runInTenant(UUID tenantId, Runnable action) {
        callInTenant(tenantId, () -> {
            action.run();
            return null;
        });
    }

    public static <T> T callAsSystem(Supplier<T> action) {
        return callWithScope(SYSTEM, action);
    }

    public static void runAsSystem(Runnable action) {
        callAsSystem(() -> {
            action.run();
            return null;
        });
    }

    private static <T> T callWithScope(Scope scope, Supplier<T> action) {
        Scope previous = CURRENT.get();
        CURRENT.set(scope);
        try {
            return action.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }
}
