package com.example.backend.common;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class KenyanPhoneNumberValidator implements ConstraintValidator<KenyanPhoneNumber, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        return PhoneNumbers.toKenyanInternational(value).isPresent();
    }
}
