package com.kenvia.capabilities.core.domain.ordering;

import com.kenvia.capabilities.core.exception.OrderingException;

/**
 * Where the order goes.
 *
 * @param street       street, number and complement as the customer wrote it
 * @param neighborhood neighborhood, used to look up the delivery fee
 * @param reference    landmark (optional)
 */
public record DeliveryAddress(String street, String neighborhood, String reference) {

    public DeliveryAddress {
        if (street == null || street.isBlank()) {
            throw new OrderingException("Informe a rua e o número do endereço de entrega.");
        }
        if (neighborhood == null || neighborhood.isBlank()) {
            throw new OrderingException("Informe o bairro do endereço de entrega.");
        }
        street = street.strip();
        neighborhood = neighborhood.strip().replaceAll("\\s+", " ");
        reference = reference == null || reference.isBlank() ? null : reference.strip();
    }
}
