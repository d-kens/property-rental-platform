import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { genericErrorMessage, statusOf } from '../../../core/http/problem-detail';
import { focusFirstInvalid } from '../../../shared/forms/focus-first-invalid';
import { TextField } from '../../../shared/forms/text-field';
import { emailValidators, notBlank } from '../../../shared/forms/validators';
import { Snackbar } from '../../../shared/snackbar/snackbar';

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule, RouterLink, TextField],
  templateUrl: './login.html',
})
export class Login {
  private readonly auth = inject(AuthService);
  private readonly snackbar = inject(Snackbar);
  private readonly router = inject(Router);
  private readonly navigationState = (
    this.router.currentNavigation() ?? this.router.lastSuccessfulNavigation()
  )?.extras.state;

  protected readonly form = inject(NonNullableFormBuilder).group({
    email: [this.navigationState?.['email'] ?? '', emailValidators],
    password: ['', notBlank],
  });
  protected readonly sessionEnded = this.navigationState?.['sessionEnded'] === true;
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
      .login(this.form.getRawValue())
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: () => this.router.navigateByUrl('/dashboard'),
        error: (error) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    const status = statusOf(error);
    if (status === 401) {
      this.rejected.set(true);
      this.snackbar.failure("That email and password don't match. Check both and try again.");
    } else if (status === 403) {
      this.snackbar.failure("This account is suspended, so you can't sign in.");
    } else {
      this.snackbar.failure(genericErrorMessage(error));
    }
  }
}
