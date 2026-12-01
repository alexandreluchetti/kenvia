package com.kenvia.capabilities.dataprovider.catalog;

import com.kenvia.capabilities.core.gateway.catalog.CatalogTransactionGateway;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

public class SpringCatalogTransactionGateway implements CatalogTransactionGateway {

    private final TransactionTemplate template;

    public SpringCatalogTransactionGateway(PlatformTransactionManager transactionManager) {
        this.template = new TransactionTemplate(transactionManager);
    }

    @Override
    public <T> T inTransaction(Supplier<T> action) {
        return template.execute(status -> action.get());
    }
}
