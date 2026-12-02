package com.kenvia.capabilities.entrypoint.ordering;

import com.kenvia.capabilities.core.domain.ordering.CartItem;
import com.kenvia.capabilities.core.domain.ordering.Order;
import com.kenvia.capabilities.core.usecase.catalog.BusinessProfileUseCases;
import com.kenvia.capabilities.core.usecase.ordering.OrderUseCases;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Orders of the day (read-only until the panel/kanban of Phase 5). Owners and attendants of the tenant. */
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
}
