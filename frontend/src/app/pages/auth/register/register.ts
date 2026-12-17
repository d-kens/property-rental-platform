import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { genericErrorMessage, problemOf, statusOf } from '../../../core/http/problem-detail';
import { focusFirstInvalid } from '../../../shared/forms/focus-first-invalid';
import { TextField } from '../../../shared/forms/text-field';
import {
  emailValidators,
  newPasswordValidators,
  notBlank,
  phoneNumber,
} from '../../../shared/forms/validators';
import { Snackbar } from '../../../shared/snackbar/snackbar';

type TakenField = 'email' | 'phoneNumber';

@Component({
  selector: 'app-register',
  imports: [ReactiveFormsModule, RouterLink, TextField],
  templateUrl: './register.html',
  styleUrl: './register.css',
})
export class Register {
  private readonly auth = inject(AuthService);
  private readonly snackbar = inject(Snackbar);
  private readonly router = inject(Router);

  protected readonly form = inject(NonNullableFormBuilder).group({
    firstName: ['', [notBlank, Validators.maxLength(100)]],
    lastName: ['', [notBlank, Validators.maxLength(100)]],
    email: ['', emailValidators],
    phoneNumber: ['', phoneNumber],
    password: ['', newPasswordValidators],
  });
  protected readonly submitted = signal(false);
  protected readonly submitting = signal(false);
  protected readonly taken = signal<TakenField | null>(null);

  protected submit(): void {
    if (this.submitting()) {
      return;
    }
    this.submitted.set(true);
    this.snackbar.dismiss();
    this.taken.set(null);
    if (this.form.invalid) {
      focusFirstInvalid(this.form);
      return;
    }

    const value = this.form.getRawValue();
    this.submitting.set(true);
    this.auth
      .register({ ...value, phoneNumber: value.phoneNumber.trim() || null })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => this.router.navigateByUrl('/dashboard'),
        error: (error) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    const detail = problemOf(error).detail ?? '';
    if (statusOf(error) === 409 && detail.startsWith('Email')) {
      this.taken.set('email');
      this.snackbar.failure('This email already has an account.', {
        label: 'Sign in instead',
        run: () =>
          this.router.navigateByUrl('/login', {
            state: { email: this.form.getRawValue().email },
          }),
      });
    } else if (statusOf(error) === 409 && detail.startsWith('Phone')) {
      this.taken.set('phoneNumber');
      this.snackbar.failure(
        'Another account uses this phone number. Use a different one or leave it out.',
      );
    } else {
      this.snackbar.failure(genericErrorMessage(error));
    }
  }
}
