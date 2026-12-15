import { Component, inject, input, signal } from '@angular/core';
import { AuthService } from '../../core/auth/auth.service';
import { genericErrorMessage, problemOf, statusOf } from '../../core/http/problem-detail';
import { Countdown } from '../countdown/countdown';

@Component({
  selector: 'app-verify-email-banner',
  templateUrl: './verify-email-banner.html',
  styleUrl: './verify-email-banner.css',
})
export class VerifyEmailBanner {
  private readonly auth = inject(AuthService);

  readonly email = input.required<string>();

  protected readonly state = signal<'idle' | 'sending' | 'sent' | 'too-soon'>('idle');
  protected readonly wait = new Countdown();
  protected readonly error = signal<string | null>(null);

  protected resend(): void {
    this.error.set(null);
    this.state.set('sending');
    this.auth.resendVerification().subscribe({
      next: ({ retryAfterSeconds }) => {
        this.state.set('sent');
        this.wait.start(retryAfterSeconds);
      },
      error: (error) => {
        if (statusOf(error) === 429) {
          this.state.set('too-soon');
          this.wait.start(problemOf(error).retryAfterSeconds ?? 60);
          return;
        }
        this.state.set('idle');
        this.error.set(genericErrorMessage(error));
      },
    });
  }
}
