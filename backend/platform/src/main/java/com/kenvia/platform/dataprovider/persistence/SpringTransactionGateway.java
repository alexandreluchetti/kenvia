package com.kenvia.platform.dataprovider.persistence;

import com.kenvia.platform.core.gateway.TransactionGateway;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

public class SpringTransactionGateway implements TransactionGateway {

    private final TransactionTemplate transactionTemplate;

    public SpringTransactionGateway(TransactionTemplate transactionTemplate) {
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    public <T> T inTransaction(Supplier<T> action) {
        return transactionTemplate.execute(status -> action.get());
    }
}
