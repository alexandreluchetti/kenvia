package com.kenvia.vertical.restaurant.entrypoint.vertical;

import com.kenvia.capabilities.core.domain.catalog.MenuItem;
import com.kenvia.capabilities.core.domain.catalog.Money;
import com.kenvia.capabilities.core.exception.CatalogValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

/** Defensive parsing of tool arguments produced by the LLM (never trust their shape). */
final class ToolArgs {

    private ToolArgs() {
    }

    static String string(Map<String, Object> args, String name) {
        Object value = args.get(name);
        return value == null ? null : String.valueOf(value).strip();
    }

    /** Whole number argument (accepts 2, 2.0 and "2"); null when absent. */
    static Integer integer(Map<String, Object> args, String name) {
        Object value = args.get(name);
        if (value == null || (value instanceof String s && s.isBlank())) {
            return null;
        }
        try {
            BigDecimal number = value instanceof Number n ? new BigDecimal(n.toString())
                    : new BigDecimal(String.valueOf(value).strip());
            return number.intValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new CatalogValidationException("Número inválido em " + name + ": " + value);
        }
    }

    static boolean bool(Map<String, Object> args, String name) {
        Object value = args.get(name);
        return value instanceof Boolean b ? b : value != null && Boolean.parseBoolean(String.valueOf(value).strip());
    }

    /** Amount in reais (number or "R$ 50,00") converted to cents; null when absent. */
    static Long cents(Map<String, Object> args, String name) {
        Object value = args.get(name);
        if (value == null || (value instanceof String s && s.isBlank())) {
            return null;
        }
        return Money.cents(price(value));
    }

    static LocalDate date(Map<String, Object> args, String name, LocalDate fallback) {
        String value = string(args, name);
        if (value == null || value.isEmpty()) {
            return fallback;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new CatalogValidationException("Data inválida: " + value + " (use AAAA-MM-DD).");
        }
    }

    static List<MenuItem> menuItems(Map<String, Object> args) {
        if (!(args.get("items") instanceof List<?> rawItems) || rawItems.isEmpty()) {
            throw new CatalogValidationException("Informe os itens do cardápio.");
        }
        return rawItems.stream().map(ToolArgs::menuItem).toList();
    }

    private static MenuItem menuItem(Object raw) {
        if (!(raw instanceof Map<?, ?> item)) {
            throw new CatalogValidationException("Item do cardápio em formato inválido.");
        }
        Object name = item.get("name");
        Object description = item.get("description");
        if (!(item.get("options") instanceof List<?> rawOptions)) {
            throw new CatalogValidationException("O item \"" + name + "\" está sem preços.");
        }
        List<MenuItem.Option> options = rawOptions.stream().map(ToolArgs::option).toList();
        return new MenuItem(null, name == null ? null : String.valueOf(name),
                description == null ? null : String.valueOf(description), options);
    }

    private static MenuItem.Option option(Object raw) {
        if (!(raw instanceof Map<?, ?> option)) {
            throw new CatalogValidationException("Preço em formato inválido.");
        }
        Object label = option.get("label");
        return new MenuItem.Option(label == null ? null : String.valueOf(label), Money.cents(price(option.get("price"))));
    }

    private static BigDecimal price(Object value) {
        if (value instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        if (value instanceof String text) {
            try {
                String plain = text.replace("R$", "").strip();
                // pt-BR "1.234,50" -> 1234.50; "18.50" (already decimal point) is kept
                String normalized = plain.contains(",") ? plain.replace(".", "").replace(',', '.') : plain;
                return new BigDecimal(normalized);
            } catch (NumberFormatException e) {
                throw new CatalogValidationException("Preço inválido: " + text);
            }
        }
        throw new CatalogValidationException("Preço ausente.");
    }
}
