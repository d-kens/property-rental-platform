package com.example.backend.common;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PhoneNumbers {

    private static final Pattern KENYAN_MOBILE_NUMBER = Pattern.compile("^(?:\\+?254|0)?([17]\\d{8})$");

    private PhoneNumbers() {
    }

    public static Optional<String> normalize(String input) {
        if (input == null) {
            return Optional.empty();
        }
        Matcher matcher = KENYAN_MOBILE_NUMBER.matcher(input.replaceAll("[\\s-]", ""));
        return matcher.matches() ? Optional.of("+254" + matcher.group(1)) : Optional.empty();
    }
}
