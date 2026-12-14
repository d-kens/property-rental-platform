package com.example.backend.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class PhoneNumbersTest {

    @ParameterizedTest
    @ValueSource(strings = {"0712345678", "712345678", "254712345678", "+254712345678", "0712 345 678", "0712-345-678"})
    void convertsSafaricomStyleNumbersToInternationalFormat(String input) {
        assertThat(PhoneNumbers.normalize(input)).contains("+254712345678");
    }

    @Test
    void convertsNumbersStartingWithOne() {
        assertThat(PhoneNumbers.normalize("0112345678")).contains("+254112345678");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0812345678", "071234567", "07123456789", "+1234567890", "+255712345678", "07123abc78"})
    void rejectsInvalidNumbers(String input) {
        assertThat(PhoneNumbers.normalize(input)).isEmpty();
    }

    @Test
    void returnsEmptyForNull() {
        assertThat(PhoneNumbers.normalize(null)).isEmpty();
    }
}
