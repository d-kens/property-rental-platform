import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { genericErrorMessage } from '../../../core/http/problem-detail';
import { focusFirstInvalid } from '../../../shared/forms/focus-first-invalid';
import { Countdown } from '../../../shared/countdown/countdown';
import { FormAlert } from '../../../shared/forms/form-alert';
import { TextField } from '../../../shared/forms/text-field';
import { emailValidators } from '../../../shared/forms/validators';
import { StatusIcon } from '../../../shared/status-icon/status-icon';

@Component({
  selector: 'app-forgot-password',
  imports: [ReactiveFormsModule, RouterLink, TextField, FormAlert, StatusIcon],
  templateUrl: './forgot-password.html',
  styleUrl: './forgot-password.css',
})
export class ForgotPassword {
  private readonly auth = inject(AuthService);
  private readonly navigationState = inject(Router).currentNavigation()?.extras.state;

  protected readonly form = inject(NonNullableFormBuilder).group({
    email: [this.navigationState?.['email'] ?? '', emailValidators],
  });
  protected readonly submitted = signal(false);
  protected readonly submitting = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly sentTo = signal<string | null>(null);
  protected readonly resent = signal(false);
  protected readonly wait = new Countdown();

  protected submit(): void {
    if (this.submitting()) {
      return;
    }
    this.submitted.set(true);
    this.error.set(null);
    if (this.form.invalid) {
      focusFirstInvalid(this.form);
      return;
    }

    this.send(this.form.getRawValue().email);
  }

  protected send(email: string): void {
    this.error.set(null);
    this.submitting.set(true);
    this.auth
      .forgotPassword(email)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: ({ retryAfterSeconds }) => {
          this.resent.set(this.sentTo() !== null);
          this.sentTo.set(email);
          this.wait.start(retryAfterSeconds);
        },
        error: (error) => this.error.set(genericErrorMessage(error)),
      });
  }

  protected changeEmail(): void {
    this.error.set(null);
    this.resent.set(false);
    this.sentTo.set(null);
    this.wait.stop();
  }
}
