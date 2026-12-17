import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { finalize } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { problemOf, statusOf } from '../../../core/http/problem-detail';
import { focusFirstInvalid } from '../../../shared/forms/focus-first-invalid';
import { TextField } from '../../../shared/forms/text-field';
import { emailValidators, notBlank } from '../../../shared/forms/validators';
import { Snackbar } from '../../../shared/snackbar/snackbar';
import { accountErrorMessage } from '../account-error-message';

type RejectedField = 'newEmail' | 'currentPassword';

@Component({
  selector: 'app-email-form',
  imports: [ReactiveFormsModule, TextField],
  templateUrl: './email-form.html',
  styleUrl: '../account-form.css',
})
export class EmailForm {
  private readonly auth = inject(AuthService);
  private readonly snackbar = inject(Snackbar);

  protected readonly currentEmail = computed(() => this.auth.user()?.email ?? '');
  protected readonly pendingEmail = signal<string | null>(null);
  protected readonly form = inject(NonNullableFormBuilder).group({
    newEmail: ['', emailValidators],
    currentPassword: ['', notBlank],
  });
  protected readonly submitted = signal(false);
  protected readonly submitting = signal(false);
  protected readonly rejected = signal<RejectedField | null>(null);

  constructor() {
    this.auth
      .pendingEmailChange()
      .pipe(takeUntilDestroyed())
      .subscribe({
        next: ({ newEmail }) => this.pendingEmail.set(newEmail),
        error: () => undefined,
      });
  }

  protected submit(): void {
    if (this.submitting()) {
      return;
    }
    this.submitted.set(true);
    this.snackbar.dismiss();
    this.rejected.set(null);
    if (this.form.invalid) {
      focusFirstInvalid(this.form);
      return;
    }

    const request = this.form.getRawValue();
    if (request.newEmail.toLowerCase() === this.currentEmail().toLowerCase()) {
      this.reject('newEmail', 'This is already your email address.');
      return;
    }

    this.submitting.set(true);
    this.auth
      .changeEmail(request)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.pendingEmail.set(request.newEmail);
          this.submitted.set(false);
          this.form.reset();
          this.snackbar.success(`We've sent a link to ${request.newEmail}.`);
        },
        error: (error) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    const { errors, retryAfterSeconds } = problemOf(error);
    if (statusOf(error) === 400 && !errors) {
      this.reject('currentPassword', "Your current password isn't right. Check it and try again.");
    } else if (statusOf(error) === 409) {
      this.reject('newEmail', 'Another account uses this email. Use a different one.');
    } else if (statusOf(error) === 429) {
      const minutes = Math.ceil((retryAfterSeconds ?? 60) / 60);
      this.snackbar.failure(
        `We sent you a link recently. Try again in ${minutes} ${minutes === 1 ? 'minute' : 'minutes'}.`,
      );
    } else {
      this.snackbar.failure(accountErrorMessage(error));
    }
  }

  private reject(field: RejectedField, message: string): void {
    this.rejected.set(field);
    this.snackbar.failure(message);
  }
}
