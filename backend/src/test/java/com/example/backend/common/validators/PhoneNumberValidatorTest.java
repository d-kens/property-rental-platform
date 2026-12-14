package com.example.backend.common.validators;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PhoneNumberValidatorTest {

    private final PhoneNumberValidator validator = new PhoneNumberValidator();

    @Test
    void acceptsNullAndBlankBecausePhoneNumberIsOptional() {
        assertThat(validator.isValid(null, null)).isTrue();
        assertThat(validator.isValid("  ", null)).isTrue();
    }

    @Test
    void acceptsValidKenyanNumber() {
        assertThat(validator.isValid("0712345678", null)).isTrue();
    }

    @Test
    void rejectsInvalidNumber() {
        assertThat(validator.isValid("0812345678", null)).isFalse();
    }
}
