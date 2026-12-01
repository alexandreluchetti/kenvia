package com.kenvia.capabilities.core.domain.ordering;

import com.kenvia.capabilities.core.exception.OrderingException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The order being assembled in a customer conversation (one cart per conversation). All totals are computed here,
 * never by the LLM.
 * <p>
 * {@code version} increases on every change. {@code reviewedVersion}/{@code reviewedAt} record which version the
 * customer was shown as a summary, and when: an order can only be placed from the exact version the customer
 * reviewed, confirmed by a message sent after the summary.
 *
 * @param deliveryFeeCents fee found in the establishment's table; null unless {@code feeStatus} is KNOWN
 */
public record Cart(UUID conversationId, UUID tenantId, String customerPhone, String customerName, List<CartItem> items,
                   DeliveryAddress address, DeliveryFeeStatus feeStatus, Long deliveryFeeCents, PaymentChoice payment,
                   int version, Integer reviewedVersion, Instant reviewedAt, Instant updatedAt) {

    public Cart {
        Objects.requireNonNull(conversationId, "conversationId");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(customerPhone, "customerPhone");
        Objects.requireNonNull(updatedAt, "updatedAt");
        items = items == null ? List.of() : List.copyOf(items);
        feeStatus = feeStatus == null ? DeliveryFeeStatus.NOT_SET : feeStatus;
        if (feeStatus != DeliveryFeeStatus.KNOWN) {
            deliveryFeeCents = null;
        } else if (deliveryFeeCents == null || deliveryFeeCents < 0) {
            throw new IllegalArgumentException("A known delivery fee needs a non-negative value");
        }
    }

    public static Cart empty(UUID conversationId, UUID tenantId, String customerPhone, String customerName,
                             Instant now) {
        return new Cart(conversationId, tenantId, customerPhone, customerName, List.of(), null,
                DeliveryFeeStatus.NOT_SET, null, null, 0, null, null, now);
    }

    public boolean isEmpty() {
        return items.isEmpty();
    }

    public long subtotalCents() {
        return items.stream().mapToLong(CartItem::totalCents).reduce(0, Math::addExact);
    }

    /** Subtotal plus the delivery fee when it is known (a fee "to confirm" is not included). */
    public long totalCents() {
        return Math.addExact(subtotalCents(), deliveryFeeCents == null ? 0 : deliveryFeeCents);
    }

    /** What is still missing to place the order, in pt-BR (empty = ready). */
    public List<String> missing() {
        List<String> missing = new ArrayList<>();
        if (items.isEmpty()) {
            missing.add("itens do pedido");
        }
        if (address == null) {
            missing.add("endereço de entrega (rua, número e bairro)");
        }
        if (payment == null) {
            missing.add("forma de pagamento");
        }
        return missing;
    }

    public boolean isComplete() {
        return missing().isEmpty();
    }

    /** True when the customer was shown a summary of exactly this version. */
    public boolean isReviewed() {
        return reviewedVersion != null && reviewedVersion == version;
    }

    /**
     * True when the customer was shown the summary of this exact version <em>before</em> {@code customerRepliedAt}:
     * the reply can only confirm a summary the customer had already seen (never one shown in the same turn).
     */
    public boolean wasReviewedBefore(Instant customerRepliedAt) {
        return isReviewed() && reviewedAt != null && customerRepliedAt != null
                && reviewedAt.isBefore(customerRepliedAt);
    }

    /** Cash payment whose bill does not cover the total. */
    public boolean changeIsInsufficient() {
        return payment != null && payment.changeForCents() != null && payment.changeForCents() < totalCents();
    }

    // ---- changes (each one invalidates a previous review) -------------------------------------------------

    /** Adds the item, merging it with an identical line (same product, option and remarks). */
    public Cart add(CartItem item, Instant now) {
        List<CartItem> lines = new ArrayList<>(items);
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).sameProductAs(item)) {
                lines.set(i, lines.get(i).withQuantity(lines.get(i).quantity() + item.quantity()));
                return withItems(lines, now);
            }
        }
        lines.add(item);
        return withItems(lines, now);
    }

    /** @param line 1-based position, as shown to the customer */
    public Cart update(int line, Integer quantity, String notes, Instant now) {
        List<CartItem> lines = new ArrayList<>(items);
        CartItem item = lines.get(index(line));
        if (quantity != null) {
            item = item.withQuantity(quantity);
        }
        if (notes != null) {
            item = item.withNotes(notes);
        }
        lines.set(index(line), item);
        return withItems(lines, now);
    }

    /** @param line 1-based position, as shown to the customer */
    public Cart remove(int line, Instant now) {
        List<CartItem> lines = new ArrayList<>(items);
        lines.remove(index(line));
        return withItems(lines, now);
    }

    public Cart withAddress(DeliveryAddress newAddress, DeliveryFeeStatus newFeeStatus, Long newFeeCents,
                            Instant now) {
        Objects.requireNonNull(newAddress, "newAddress");
        return new Cart(conversationId, tenantId, customerPhone, customerName, items, newAddress, newFeeStatus,
                newFeeCents, payment, version + 1, null, null, now);
    }

    public Cart withPayment(PaymentChoice newPayment, Instant now) {
        Objects.requireNonNull(newPayment, "newPayment");
        return new Cart(conversationId, tenantId, customerPhone, customerName, items, address, feeStatus,
                deliveryFeeCents, newPayment, version + 1, null, null, now);
    }

    /** Records that the customer was shown the summary of the current version. */
    public Cart reviewed(Instant now) {
        return new Cart(conversationId, tenantId, customerPhone, customerName, items, address, feeStatus,
                deliveryFeeCents, payment, version, version, now, now);
    }

    private Cart withItems(List<CartItem> newItems, Instant now) {
        return new Cart(conversationId, tenantId, customerPhone, customerName, newItems, address, feeStatus,
                deliveryFeeCents, payment, version + 1, null, null, now);
    }

    private int index(int line) {
        if (line < 1 || line > items.size()) {
            throw new OrderingException(items.isEmpty() ? "O carrinho está vazio."
                    : "Item " + line + " não existe no carrinho (há " + items.size() + " item(ns)).");
        }
        return line - 1;
    }
}
