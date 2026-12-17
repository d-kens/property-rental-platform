import { Component, computed, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { finalize } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { problemOf, statusOf } from '../../../core/http/problem-detail';
import { focusFirstInvalid } from '../../../shared/forms/focus-first-invalid';
import { TextField } from '../../../shared/forms/text-field';
import { notBlank, phoneNumber } from '../../../shared/forms/validators';
import { accountErrorMessage } from '../account-error-message';
import { localPhoneNumber } from '../local-phone-number';
import { Snackbar } from '../../../shared/snackbar/snackbar';

@Component({
  selector: 'app-profile-form',
  imports: [ReactiveFormsModule, TextField],
  templateUrl: './profile-form.html',
  styleUrl: '../account-form.css',
})
export class ProfileForm {
  private readonly auth = inject(AuthService);
  private readonly snackbar = inject(Snackbar);

  private readonly user = this.auth.user()!;

  protected readonly form = inject(NonNullableFormBuilder).group({
    firstName: [this.user.firstName, [notBlank, Validators.maxLength(100)]],
    lastName: [this.user.lastName, [notBlank, Validators.maxLength(100)]],
    email: [{ value: this.user.email, disabled: true }],
    phoneNumber: [localPhoneNumber(this.user.phoneNumber), phoneNumber],
  });
  protected readonly emailHint = computed(
    () =>
      `${this.auth.user()?.emailVerified ? 'Verified' : 'Not verified yet'}. Your email can't be changed.`,
  );
  protected readonly submitted = signal(false);
  protected readonly submitting = signal(false);
  protected readonly taken = signal(false);

  protected submit(): void {
    if (this.submitting()) {
      return;
    }
    this.submitted.set(true);
    this.snackbar.dismiss();
    this.taken.set(false);
    if (this.form.invalid) {
      focusFirstInvalid(this.form);
      return;
    }

    const { firstName, lastName, phoneNumber } = this.form.getRawValue();
    this.submitting.set(true);
    this.auth
      .updateProfile({ firstName, lastName, phoneNumber: phoneNumber.trim() || null })
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: (user) => {
          this.form.patchValue({ ...user, phoneNumber: localPhoneNumber(user.phoneNumber) });
          this.snackbar.success('Changes saved.');
        },
        error: (error) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    if (statusOf(error) === 409 && problemOf(error).detail?.startsWith('Phone')) {
      this.taken.set(true);
      this.snackbar.failure(
        'Another account uses this phone number. Use a different one or leave it out.',
      );
    } else {
      this.snackbar.failure(accountErrorMessage(error));
    }
  }
}
