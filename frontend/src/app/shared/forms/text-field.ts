import { Component, computed, input, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule, ValidationErrors } from '@angular/forms';
import { switchMap } from 'rxjs';

@Component({
  selector: 'app-text-field',
  imports: [ReactiveFormsModule],
  templateUrl: './text-field.html',
  styleUrl: './text-field.css',
})
export class TextField {
  readonly fieldId = input.required<string>();
  readonly label = input.required<string>();
  readonly control = input.required<FormControl<string>>();
  readonly requiredMessage = input('');
  readonly type = input<'text' | 'email' | 'tel' | 'password'>('text');
  readonly autocomplete = input.required<string>();
  readonly hint = input('');
  readonly placeholder = input('');
  readonly submitted = input.required<boolean>();
  readonly rejected = input(false);

  protected readonly revealed = signal(false);
  protected readonly inputType = computed(() =>
    this.type() === 'password' && this.revealed() ? 'text' : this.type(),
  );

  private readonly controlEvent = toSignal(
    toObservable(this.control).pipe(switchMap((control) => control.events)),
  );

  protected readonly error = computed(() => {
    this.controlEvent();
    const { errors } = this.control();
    return this.submitted() && errors ? this.messageFor(errors) : null;
  });

  protected readonly hasValue = computed(() => {
    this.controlEvent();
    return this.control().value !== '';
  });

  private messageFor(errors: ValidationErrors): string {
    if (errors['required']) {
      return this.requiredMessage();
    }
    if (errors['email']) {
      return 'Enter a full email address, like name@example.com';
    }
    if (errors['phoneNumber']) {
      return 'Enter a Kenyan mobile number, like 0712 345 678';
    }
    if (errors['minlength']) {
      return `Use at least ${errors['minlength'].requiredLength} characters`;
    }
    return `Use ${errors['maxlength'].requiredLength} characters or fewer`;
  }
}
