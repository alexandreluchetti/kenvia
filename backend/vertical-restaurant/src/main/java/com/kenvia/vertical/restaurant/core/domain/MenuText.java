package com.kenvia.vertical.restaurant.core.domain;

import com.kenvia.capabilities.core.domain.catalog.MenuItem;
import com.kenvia.capabilities.core.domain.catalog.Money;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * WhatsApp-ready texts built by code (never by the LLM), so prices shown to the owner are exactly what is saved.
 */
public final class MenuText {

    private static final Locale PT_BR = Locale.of("pt", "BR");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private MenuText() {
    }

    /** e.g. "segunda-feira, 01/12/2026" */
    public static String date(LocalDate date) {
        return date.getDayOfWeek().getDisplayName(TextStyle.FULL, PT_BR) + ", " + DATE.format(date);
    }

    public static String menu(LocalDate date, List<MenuItem> items, String notes) {
        StringBuilder text = new StringBuilder("*Cardápio de ").append(date(date)).append("*\n");
        for (MenuItem item : items) {
            text.append("• *").append(item.name()).append("* — ").append(options(item)).append('\n');
            if (item.description() != null) {
                text.append("   _").append(item.description()).append("_\n");
            }
        }
        if (notes != null) {
            text.append("Obs.: ").append(notes).append('\n');
        }
        return text.toString().strip();
    }

    private static String options(MenuItem item) {
        if (item.options().size() == 1) {
            MenuItem.Option only = item.options().getFirst();
            return (isGenericLabel(only.label()) ? "" : only.label() + " ") + Money.format(only.priceCents());
        }
        return item.options().stream()
                .map(o -> o.label() + " " + Money.format(o.priceCents()))
                .collect(Collectors.joining(" · "));
    }

    private static boolean isGenericLabel(String label) {
        String l = label.toLowerCase(PT_BR);
        return l.equals("único") || l.equals("unico") || l.equals("padrão") || l.equals("padrao");
    }
}
