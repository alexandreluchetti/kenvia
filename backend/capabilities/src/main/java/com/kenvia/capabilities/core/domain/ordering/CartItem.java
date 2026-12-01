package com.kenvia.capabilities.core.domain.ordering;

import com.kenvia.capabilities.core.exception.OrderingException;

import java.util.Objects;
import java.util.UUID;

/**
 * A line of a cart or order. The unit price is copied from the menu when the item is added, so the order keeps the
 * price the customer saw even if the menu changes later.
 *
 * @param menuItemId id of the menu item it came from (traceability)
 * @param option     sellable option of the item, e.g. "M"
 * @param notes      customer remarks for this line, e.g. "sem cebola" (optional)
 */
public record CartItem(UUID id, UUID menuItemId, String name, String option, long unitPriceCents, int quantity,
                       String notes) {

    public static final int MAX_QUANTITY = 50;

    public CartItem {
        Objects.requireNonNull(id, "id");
        if (name == null || name.isBlank()) {
            throw new OrderingException("Item sem nome.");
        }
        if (option == null || option.isBlank()) {
            throw new OrderingException("Informe o tamanho/opção de \"" + name.strip() + "\".");
        }
        if (unitPriceCents <= 0) {
            throw new OrderingException("Preço inválido para \"" + name.strip() + "\".");
        }
        if (quantity < 1 || quantity > MAX_QUANTITY) {
            throw new OrderingException("A quantidade deve ficar entre 1 e " + MAX_QUANTITY + ".");
        }
        name = name.strip();
        option = option.strip();
        notes = notes == null || notes.isBlank() ? null : notes.strip();
    }

    public long totalCents() {
        return Math.multiplyExact(unitPriceCents, quantity);
    }

    public CartItem withQuantity(int newQuantity) {
        return new CartItem(id, menuItemId, name, option, unitPriceCents, newQuantity, notes);
    }

    public CartItem withNotes(String newNotes) {
        return new CartItem(id, menuItemId, name, option, unitPriceCents, quantity, newNotes);
    }

    /** Same product, option and remarks: adding it again only increases the quantity. */
    boolean sameProductAs(CartItem other) {
        return Objects.equals(menuItemId, other.menuItemId) && option.equalsIgnoreCase(other.option)
                && Objects.equals(notes, other.notes);
    }
}
