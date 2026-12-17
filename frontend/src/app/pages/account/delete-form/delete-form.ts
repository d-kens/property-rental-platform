import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { problemOf, statusOf } from '../../../core/http/problem-detail';
import { focusFirstInvalid } from '../../../shared/forms/focus-first-invalid';
import { TextField } from '../../../shared/forms/text-field';
import { notBlank } from '../../../shared/forms/validators';
import { accountErrorMessage } from '../account-error-message';
import { Snackbar } from '../../../shared/snackbar/snackbar';

@Component({
  selector: 'app-delete-form',
  imports: [ReactiveFormsModule, TextField],
  templateUrl: './delete-form.html',
  styleUrl: '../account-form.css',
})
export class DeleteForm {
  private readonly auth = inject(AuthService);
  private readonly snackbar = inject(Snackbar);
  private readonly router = inject(Router);

  protected readonly form = inject(NonNullableFormBuilder).group({
    deletePassword: ['', notBlank],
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
      .deleteAccount(this.form.getRawValue().deletePassword)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.snackbar.success('Your account has been deleted.');
          this.router.navigateByUrl('/login');
        },
        error: (error) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    if (statusOf(error) === 400 && !problemOf(error).errors) {
      this.rejected.set(true);
      this.snackbar.failure("That password isn't right. Check it and try again.");
    } else if (statusOf(error) === 409) {
      this.snackbar.failure("Admins can't delete their own account.");
    } else {
      this.snackbar.failure(accountErrorMessage(error));
    }
  }
}
