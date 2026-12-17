import { Location } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { genericErrorMessage, problemOf, statusOf } from '../../../core/http/problem-detail';
import { focusFirstInvalid } from '../../../shared/forms/focus-first-invalid';
import { TextField } from '../../../shared/forms/text-field';
import { newPasswordValidators } from '../../../shared/forms/validators';
import { StatusIcon } from '../../../shared/status-icon/status-icon';
import { Snackbar } from '../../../shared/snackbar/snackbar';

@Component({
  selector: 'app-reset-password',
  imports: [ReactiveFormsModule, RouterLink, TextField, StatusIcon],
  templateUrl: './reset-password.html',
})
export class ResetPassword {
  private readonly auth = inject(AuthService);
  private readonly snackbar = inject(Snackbar);
  private readonly router = inject(Router);
  private readonly token = inject(ActivatedRoute).snapshot.queryParamMap.get('token');

  protected readonly form = inject(NonNullableFormBuilder).group({
    newPassword: ['', newPasswordValidators],
  });
  protected readonly linkInvalid = signal(!this.token);
  protected readonly submitted = signal(false);
  protected readonly submitting = signal(false);

  constructor() {
    if (this.token) {
      inject(Location).replaceState('/reset-password');
    }
  }

  protected submit(): void {
    if (this.submitting() || !this.token) {
      return;
    }
    this.submitted.set(true);
    this.snackbar.dismiss();
    if (this.form.invalid) {
      focusFirstInvalid(this.form);
      return;
    }

    this.submitting.set(true);
    this.auth
      .resetPassword(this.token, this.form.getRawValue().newPassword)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => {
          this.snackbar.success('Password updated. You can now sign in.');
          this.router.navigateByUrl('/login');
        },
        error: (error) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    if (statusOf(error) === 400 && !problemOf(error).errors) {
      this.linkInvalid.set(true);
    } else {
      this.snackbar.failure(genericErrorMessage(error));
    }
  }
}
