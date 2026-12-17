import { Component, inject, input, signal } from '@angular/core';
import { finalize } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { genericErrorMessage, problemOf, statusOf } from '../../core/http/problem-detail';
import { Countdown } from '../countdown/countdown';
import { Snackbar } from '../snackbar/snackbar';

@Component({
  selector: 'app-verify-email-banner',
  templateUrl: './verify-email-banner.html',
  styleUrl: './verify-email-banner.css',
})
export class VerifyEmailBanner {
  private readonly auth = inject(AuthService);
  private readonly snackbar = inject(Snackbar);

  readonly email = input.required<string>();

  protected readonly sending = signal(false);
  protected readonly wait = new Countdown();

  protected resend(): void {
    this.snackbar.dismiss();
    this.sending.set(true);
    this.auth
      .resendVerification()
      .pipe(finalize(() => this.sending.set(false)))
      .subscribe({
        next: ({ retryAfterSeconds }) => {
          this.wait.start(retryAfterSeconds);
          this.snackbar.success(
            `We've sent another link to ${this.email()}. Check your spam folder if you can't see it.`,
          );
        },
        error: (error) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    if (statusOf(error) === 429) {
      this.wait.start(problemOf(error).retryAfterSeconds ?? 60);
      this.snackbar.failure(
        `We sent a link to ${this.email()} recently. Check your spam folder if you can't see it.`,
      );
    } else {
      this.snackbar.failure(genericErrorMessage(error));
    }
  }
}
