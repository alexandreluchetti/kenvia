package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.messaging.AdminPhone;

import java.util.List;
import java.util.UUID;

public interface AdminPhoneGateway {

    /** @param phoneKey canonical key (see PhoneNumbers.canonical) */
    boolean isAdmin(UUID tenantId, String phoneKey);

    List<AdminPhone> list(UUID tenantId);

    void replaceAll(UUID tenantId, List<AdminPhone> phones);
}
