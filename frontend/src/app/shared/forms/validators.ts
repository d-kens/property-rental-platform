import { AbstractControl, ValidationErrors, Validators } from '@angular/forms';

const KENYAN_MOBILE_NUMBER = /^(?:\+?254|0)?[17]\d{8}$/;

export function notBlank(control: AbstractControl<string>): ValidationErrors | null {
  return control.value.trim() ? null : { required: true };
}

export function phoneNumber(control: AbstractControl<string>): ValidationErrors | null {
  const digits = control.value.replace(/[\s-]/g, '');
  return !digits || KENYAN_MOBILE_NUMBER.test(digits) ? null : { phoneNumber: true };
}

export const emailValidators = [notBlank, Validators.email, Validators.maxLength(255)];

export const newPasswordValidators = [notBlank, Validators.minLength(8), Validators.maxLength(72)];
