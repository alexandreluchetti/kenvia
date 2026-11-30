package com.kenvia.platform.core.gateway;

import java.util.function.Supplier;

/**
 * Runs a block atomically. The tenant scope (see {@code TenantContextHolder}) must already be set when this
 * is called, because the database connection is bound to the scope when the transaction opens.
 */
public interface TransactionGateway {

    <T> T inTransaction(Supplier<T> action);
}
