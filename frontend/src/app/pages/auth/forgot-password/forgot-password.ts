import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { genericErrorMessage } from '../../../core/http/problem-detail';
import { focusFirstInvalid } from '../../../shared/forms/focus-first-invalid';
import { Countdown } from '../../../shared/countdown/countdown';
import { TextField } from '../../../shared/forms/text-field';
import { emailValidators } from '../../../shared/forms/validators';
import { StatusIcon } from '../../../shared/status-icon/status-icon';
import { Snackbar } from '../../../shared/snackbar/snackbar';

@Component({
  selector: 'app-forgot-password',
  imports: [ReactiveFormsModule, RouterLink, TextField, StatusIcon],
  templateUrl: './forgot-password.html',
  styleUrl: './forgot-password.css',
})
export class ForgotPassword {
  private readonly auth = inject(AuthService);
  private readonly snackbar = inject(Snackbar);
  private readonly navigationState = inject(Router).currentNavigation()?.extras.state;

  protected readonly form = inject(NonNullableFormBuilder).group({
    email: [this.navigationState?.['email'] ?? '', emailValidators],
  });
  protected readonly submitted = signal(false);
  protected readonly submitting = signal(false);
  protected readonly sentTo = signal<string | null>(null);
  protected readonly wait = new Countdown();

  protected submit(): void {
    if (this.submitting()) {
      return;
    }
    this.submitted.set(true);
    this.snackbar.dismiss();
    if (this.form.invalid) {
      focusFirstInvalid(this.form);
      return;
    }

    this.send(this.form.getRawValue().email);
  }

  protected send(email: string): void {
    this.snackbar.dismiss();
    this.submitting.set(true);
    this.auth
      .forgotPassword(email)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: ({ retryAfterSeconds }) => {
          if (this.sentTo()) {
            this.snackbar.success('If this address has an account, another link is on its way.');
          }
          this.sentTo.set(email);
          this.wait.start(retryAfterSeconds);
        },
        error: (error) => this.snackbar.failure(genericErrorMessage(error)),
      });
  }

  protected changeEmail(): void {
    this.snackbar.dismiss();
    this.sentTo.set(null);
    this.wait.stop();
  }
}
