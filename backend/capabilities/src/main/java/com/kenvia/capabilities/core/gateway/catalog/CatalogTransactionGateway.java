package com.kenvia.capabilities.core.gateway.catalog;

import java.util.function.Supplier;

/** Runs a block atomically. The tenant scope must already be set (see TenantContextHolder). */
public interface CatalogTransactionGateway {

    <T> T inTransaction(Supplier<T> action);
}
