package com.kenvia.capabilities.core.usecase.catalog;

import com.kenvia.capabilities.core.domain.catalog.DeliveryFee;
import com.kenvia.capabilities.core.exception.CatalogValidationException;
import com.kenvia.capabilities.core.gateway.catalog.CatalogTransactionGateway;
import com.kenvia.capabilities.core.gateway.catalog.DeliveryFeeGateway;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Delivery fee table by neighborhood. A neighborhood missing from the table means "a human confirms the fee". */
public class DeliveryFeeUseCases {

    private final DeliveryFeeGateway fees;
    private final CatalogTransactionGateway transactions;

    public DeliveryFeeUseCases(DeliveryFeeGateway fees, CatalogTransactionGateway transactions) {
        this.fees = fees;
        this.transactions = transactions;
    }

    public List<DeliveryFee> list() {
        return fees.list(CatalogTenant.require()).stream()
                .sorted(Comparator.comparing(DeliveryFee::key))
                .toList();
    }

    public List<DeliveryFee> replaceAll(List<DeliveryFee> newFees) {
        UUID tenantId = CatalogTenant.require();
        Set<String> keys = new HashSet<>();
        for (DeliveryFee fee : newFees) {
            if (!keys.add(fee.key())) {
                throw new CatalogValidationException("O bairro \"" + fee.neighborhood() + "\" aparece duas vezes.");
            }
        }
        transactions.inTransaction(() -> {
            fees.replaceAll(tenantId, newFees);
            return null;
        });
        return list();
    }

    /** Fee for a neighborhood typed by a customer (accents/case/spacing insensitive). */
    public Optional<DeliveryFee> find(String neighborhood) {
        if (neighborhood == null || neighborhood.isBlank()) {
            return Optional.empty();
        }
        return fees.findByKey(CatalogTenant.require(), DeliveryFee.keyOf(neighborhood));
    }
}
