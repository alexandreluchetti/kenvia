package com.kenvia.platform.core.usecase.event;

import com.kenvia.api.event.DomainEvent;
import com.kenvia.api.event.DomainEventPublisher;
import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.api.vertical.Vertical;
import com.kenvia.platform.core.domain.Tenant;
import com.kenvia.platform.core.domain.realtime.PanelEvent;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import com.kenvia.platform.core.gateway.TenantGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.gateway.VerticalRegistryGateway;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * Delivers domain events to the vertical of the event's tenant ({@link Vertical#onEvent}), synchronously and inside
 * that tenant's scope, then tells the tenant's panels (by event name only: the platform knows no niche types).
 * A failing handler is logged and never propagates: the change that produced the event is already committed, and a
 * notification failure must not undo it or fail the caller (e.g. a payment webhook).
 */
public class VerticalEventDispatcher implements DomainEventPublisher {

    private static final System.Logger LOG = System.getLogger(VerticalEventDispatcher.class.getName());

    private final TenantGateway tenants;
    private final Supplier<VerticalRegistryGateway> verticals;
    private final TransactionGateway transactions;
    private final PanelNotificationGateway panel;

    /**
     * @param verticals resolved lazily: verticals themselves use capabilities that publish events
     */
    public VerticalEventDispatcher(TenantGateway tenants, Supplier<VerticalRegistryGateway> verticals,
                                   TransactionGateway transactions, PanelNotificationGateway panel) {
        this.tenants = tenants;
        this.verticals = verticals;
        this.transactions = transactions;
        this.panel = panel;
    }

    @Override
    public void publish(DomainEvent event) {
        try {
            TenantContextHolder.runInTenant(event.tenantId(), () -> {
                Optional<Vertical> vertical = transactions.inTransaction(() -> tenants.findById(event.tenantId()))
                        .map(Tenant::verticalId)
                        .flatMap(id -> verticals.get().find(id));
                if (vertical.isEmpty()) {
                    LOG.log(System.Logger.Level.WARNING, "No vertical to handle {0} of tenant {1}",
                            event.getClass().getSimpleName(), event.tenantId());
                    return;
                }
                vertical.get().onEvent(event);
            });
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "Handler of " + event.getClass().getSimpleName() + " "
                    + event.eventId() + " failed (tenant " + event.tenantId() + ")", e);
        }
        panel.publish(event.tenantId(), PanelEvent.domain(event.getClass().getSimpleName()));
    }
}
