package com.kenvia.capabilities.entrypoint.ordering;

import com.kenvia.capabilities.core.domain.ordering.CartItem;
import com.kenvia.capabilities.core.domain.ordering.Order;
import com.kenvia.capabilities.core.domain.ordering.OrderEvent;
import com.kenvia.capabilities.core.domain.ordering.OrderStatus;
import com.kenvia.capabilities.core.domain.ordering.PaymentStatus;
import com.kenvia.capabilities.core.exception.CatalogValidationException;
import com.kenvia.capabilities.core.usecase.catalog.BusinessProfileUseCases;
import com.kenvia.capabilities.core.usecase.ordering.OrderUseCases;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Orders of the day, their history and lifecycle changes (ADR 0008). Owners and attendants of the tenant. */
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    public record LineDto(String name, String option, int quantity, long unitPriceCents, long totalCents,
                          String notes) {

        static LineDto from(CartItem item) {
            return new LineDto(item.name(), item.option(), item.quantity(), item.unitPriceCents(), item.totalCents(),
                    item.notes());
        }
    }

    public record OrderDto(UUID id, int number, String customerName, String customerPhone, List<LineDto> items,
                           String street, String neighborhood, String reference, String deliveryFeeStatus,
                           long subtotalCents, Long deliveryFeeCents, long totalCents, String paymentMethod,
                           boolean cash, Long changeForCents, String status, String paymentStatus,
                           Instant createdAt) {

        static OrderDto from(Order o) {
            return new OrderDto(o.id(), o.number(), o.customerName(), o.customerPhone(),
                    o.items().stream().map(LineDto::from).toList(), o.address().street(), o.address().neighborhood(),
                    o.address().reference(), o.feeStatus().name(), o.subtotalCents(), o.deliveryFeeCents(),
                    o.totalCents(), o.payment().method().name(), o.payment().cash(), o.payment().changeForCents(),
                    o.status().name(), o.paymentStatus().name(), o.createdAt());
        }
    }

    private final OrderUseCases orders;
    private final BusinessProfileUseCases profiles;

    public OrderController(OrderUseCases orders, BusinessProfileUseCases profiles) {
        this.orders = orders;
        this.profiles = profiles;
    }

    /** @param date day in the establishment's timezone (default: today) */
    @GetMapping
    @PreAuthorize("hasAnyRole('TENANT_OWNER','TENANT_ATTENDANT')")
    public List<OrderDto> list(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                               LocalDate date) {
        LocalDate day = date != null ? date : profiles.today();
        return orders.listForDay(day, profiles.get().timezone()).stream().map(OrderDto::from).toList();
    }

    public record EventDto(String kind, String from, String to, String actor, Instant at) {

        static EventDto from(OrderEvent e) {
            return new EventDto(e.kind().name(), e.from(), e.to(), e.actor(), e.createdAt());
        }
    }

    public record OrderDetailDto(OrderDto order, List<EventDto> history) {
    }

    public record StatusChange(String status) {
    }

    public record PaymentStatusChange(String paymentStatus) {
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('TENANT_OWNER','TENANT_ATTENDANT')")
    public OrderDetailDto get(@PathVariable UUID id) {
        return new OrderDetailDto(OrderDto.from(orders.get(id)),
                orders.history(id).stream().map(EventDto::from).toList());
    }

    /** Moves the order in its lifecycle (e.g. PREPARING, OUT_FOR_DELIVERY); the customer is notified. */
    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('TENANT_OWNER','TENANT_ATTENDANT')")
    public OrderDto changeStatus(@PathVariable UUID id, @RequestBody StatusChange body, Principal principal) {
        OrderStatus status = parse(OrderStatus.class, body == null ? null : body.status(), "status");
        return OrderDto.from(orders.changeStatus(id, status, OrderUseCases.user(principal.getName())));
    }

    /** E.g. PAID when the delivery person received cash, or PAY_ON_DELIVERY when the customer gave up on Pix. */
    @PatchMapping("/{id}/payment-status")
    @PreAuthorize("hasAnyRole('TENANT_OWNER','TENANT_ATTENDANT')")
    public OrderDto changePaymentStatus(@PathVariable UUID id, @RequestBody PaymentStatusChange body,
                                        Principal principal) {
        PaymentStatus status = parse(PaymentStatus.class, body == null ? null : body.paymentStatus(),
                "paymentStatus");
        return OrderDto.from(orders.changePaymentStatus(id, status, OrderUseCases.user(principal.getName())));
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value, String field) {
        try {
            return Enum.valueOf(type, value == null ? "" : value.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new CatalogValidationException("Valor inválido para " + field + ": " + value + ".");
        }
    }
}
