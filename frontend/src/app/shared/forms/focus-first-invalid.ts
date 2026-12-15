import { FormGroup } from '@angular/forms';

export function focusFirstInvalid(form: FormGroup): void {
  const id = Object.keys(form.controls).find((name) => form.controls[name].invalid);
  if (id) {
    document.getElementById(id)?.focus();
  }
}
