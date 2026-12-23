package com.bharat.payflow.payment.payment;

import java.time.YearMonth;

/** Card checks done before we ever call the bank. */
public final class CardUtils {

    private CardUtils() {
    }

    public static String digitsOnly(String number) {
        return number == null ? "" : number.replaceAll("[\\s-]", "");
    }

    /** Luhn checksum: catches most typos in a card number without a network call. */
    public static boolean passesLuhn(String number) {
        String digits = digitsOnly(number);
        if (digits.length() < 12 || digits.length() > 19 || !digits.chars().allMatch(Character::isDigit)) {
            return false;
        }
        int sum = 0;
        boolean doubleIt = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (doubleIt) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            doubleIt = !doubleIt;
        }
        return sum % 10 == 0;
    }

    public static String brand(String number) {
        String d = digitsOnly(number);
        if (d.startsWith("4")) {
            return "VISA";
        }
        if (d.length() >= 2) {
            int firstTwo = Integer.parseInt(d.substring(0, 2));
            if (firstTwo >= 51 && firstTwo <= 55) {
                return "MASTERCARD";
            }
        }
        if (d.startsWith("60") || d.startsWith("65") || d.startsWith("81") || d.startsWith("82")) {
            return "RUPAY";
        }
        return "UNKNOWN";
    }

    public static String last4(String number) {
        String d = digitsOnly(number);
        return d.length() <= 4 ? d : d.substring(d.length() - 4);
    }

    public static boolean isExpired(int expMonth, int expYear, YearMonth now) {
        return YearMonth.of(expYear, expMonth).isBefore(now);
    }
}
