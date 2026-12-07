package com.kenvia.platform.core.gateway;

import com.kenvia.api.payment.ChargeMethod;
import com.kenvia.api.payment.ChargeStatus;
import com.kenvia.platform.core.domain.payment.Charge;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChargeGateway {

    void create(Charge charge);

    /** Stores what the provider returned (codes, link, expiration). */
    void saveProviderData(Charge charge);

    Optional<Charge> findById(UUID chargeId);

    /** Charges of a reference (e.g. an order) with that method, newest first. */
    List<Charge> findByReference(UUID referenceId, ChargeMethod method);

    /** Compare-and-set of the status. @return false when the status was not {@code from} anymore */
    boolean updateStatus(UUID chargeId, ChargeStatus from, ChargeStatus to, String providerPaymentId, Instant at);
}
