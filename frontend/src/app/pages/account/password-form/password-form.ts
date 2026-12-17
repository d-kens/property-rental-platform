import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { finalize } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { problemOf, statusOf } from '../../../core/http/problem-detail';
import { focusFirstInvalid } from '../../../shared/forms/focus-first-invalid';
import { TextField } from '../../../shared/forms/text-field';
import { newPasswordValidators, notBlank } from '../../../shared/forms/validators';
import { accountErrorMessage } from '../account-error-message';
import { Snackbar } from '../../../shared/snackbar/snackbar';

@Component({
  selector: 'app-password-form',
  imports: [ReactiveFormsModule, TextField],
  templateUrl: './password-form.html',
  styleUrl: '../account-form.css',
})
export class PasswordForm {
  private readonly auth = inject(AuthService);
  private readonly snackbar = inject(Snackbar);

  protected readonly email = this.auth.user()!.email;

  protected readonly form = inject(NonNullableFormBuilder).group({
    currentPassword: ['', notBlank],
    newPassword: ['', newPasswordValidators],
  });
  protected readonly submitted = signal(false);
  protected readonly submitting = signal(false);
  protected readonly rejected = signal(false);

  protected submit(): void {
    if (this.submitting()) {
      return;
    }
    this.submitted.set(true);
    this.snackbar.dismiss();
    this.rejected.set(false);
    if (this.form.invalid) {
      focusFirstInvalid(this.form);
      return;
    }

    this.submitting.set(true);
    this.auth
      .changePassword(this.form.getRawValue())
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.submitted.set(false);
          this.form.reset();
          this.snackbar.success('Password changed.');
        },
        error: (error) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    if (statusOf(error) === 400 && !problemOf(error).errors) {
      this.rejected.set(true);
      this.snackbar.failure("Your current password isn't right. Check it and try again.");
    } else {
      this.snackbar.failure(accountErrorMessage(error));
    }
  }
}
