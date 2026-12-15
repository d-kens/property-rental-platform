import { Location } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { genericErrorMessage, problemOf, statusOf } from '../../../core/http/problem-detail';
import { focusFirstInvalid } from '../../../shared/forms/focus-first-invalid';
import { FormAlert } from '../../../shared/forms/form-alert';
import { TextField } from '../../../shared/forms/text-field';
import { newPasswordValidators } from '../../../shared/forms/validators';
import { StatusIcon } from '../../../shared/status-icon/status-icon';

@Component({
  selector: 'app-reset-password',
  imports: [ReactiveFormsModule, RouterLink, TextField, FormAlert, StatusIcon],
  templateUrl: './reset-password.html',
})
export class ResetPassword {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly token = inject(ActivatedRoute).snapshot.queryParamMap.get('token');

  protected readonly form = inject(NonNullableFormBuilder).group({
    newPassword: ['', newPasswordValidators],
  });
  protected readonly linkInvalid = signal(!this.token);
  protected readonly submitted = signal(false);
  protected readonly submitting = signal(false);
  protected readonly error = signal<string | null>(null);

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
    this.error.set(null);
    if (this.form.invalid) {
      focusFirstInvalid(this.form);
      return;
    }

    this.submitting.set(true);
    this.auth
      .resetPassword(this.token, this.form.getRawValue().newPassword)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => this.router.navigateByUrl('/login', { state: { passwordUpdated: true } }),
        error: (error) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    if (statusOf(error) === 400 && !problemOf(error).errors) {
      this.linkInvalid.set(true);
    } else {
      this.error.set(genericErrorMessage(error));
    }
  }
}
