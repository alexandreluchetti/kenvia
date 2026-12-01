package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.messaging.AdminPhone;
import com.kenvia.platform.core.exception.ForbiddenOperationException;
import com.kenvia.platform.core.exception.ValidationException;
import com.kenvia.platform.core.gateway.AdminPhoneGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Numbers of the current tenant that manage the store by WhatsApp (admin agent). */
public class AdminPhoneUseCases {

    public record Entry(String phone, String name) {
    }

    private final AdminPhoneGateway phones;
    private final TransactionGateway transactions;

    public AdminPhoneUseCases(AdminPhoneGateway phones, TransactionGateway transactions) {
        this.phones = phones;
        this.transactions = transactions;
    }

    public List<AdminPhone> list() {
        return phones.list(tenant());
    }

    public List<AdminPhone> replaceAll(List<Entry> entries) {
        UUID tenantId = tenant();
        List<AdminPhone> parsed = entries.stream().map(e -> new AdminPhone(tenantId, e.phone(), e.name())).toList();
        Set<String> keys = new HashSet<>();
        for (AdminPhone phone : parsed) {
            if (!keys.add(phone.key())) {
                throw new ValidationException("O número " + phone.phone() + " aparece duas vezes.");
            }
        }
        transactions.inTransaction(() -> {
            phones.replaceAll(tenantId, parsed);
            return null;
        });
        return list();
    }

    private static UUID tenant() {
        return TenantContextHolder.currentTenantId()
                .orElseThrow(() -> new ForbiddenOperationException("Operação disponível apenas para usuários de um estabelecimento."));
    }
}
