package com.example.backend.common;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = KenyanPhoneNumberValidator.class)
public @interface KenyanPhoneNumber {

    String message() default "must be a valid Kenyan phone number";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
