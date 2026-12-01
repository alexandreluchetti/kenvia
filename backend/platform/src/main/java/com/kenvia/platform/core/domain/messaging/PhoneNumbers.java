package com.kenvia.platform.core.domain.messaging;

/**
 * Phone number comparison. WhatsApp sometimes addresses Brazilian mobiles without the 9th digit
 * (55 + DDD + 8 digits), so "5511999990000" and "551199990000" must match the same person.
 */
public final class PhoneNumbers {

    private PhoneNumbers() {
    }

    public static String digits(String phone) {
        return phone == null ? "" : phone.replaceAll("\\D", "");
    }

    /** Canonical key used to compare numbers: digits only, Brazilian mobiles without the 9th digit. */
    public static String canonical(String phone) {
        String d = digits(phone);
        if (d.startsWith("55") && d.length() == 13 && d.charAt(4) == '9') {
            return d.substring(0, 4) + d.substring(5);
        }
        return d;
    }

    public static boolean isPlausible(String phone) {
        int length = digits(phone).length();
        return length >= 10 && length <= 15;
    }
}
