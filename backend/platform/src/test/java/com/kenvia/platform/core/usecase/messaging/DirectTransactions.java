package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.platform.core.gateway.TransactionGateway;

import java.util.function.Supplier;

/** Test double: runs the block directly. */
final class DirectTransactions implements TransactionGateway {

    @Override
    public <T> T inTransaction(Supplier<T> action) {
        return action.get();
    }
}
