import { Component, inject, input, signal } from '@angular/core';
import { AuthService } from '../../core/auth/auth.service';
import { genericErrorMessage } from '../../core/http/problem-detail';

@Component({
  selector: 'app-verify-email-banner',
  templateUrl: './verify-email-banner.html',
  styleUrl: './verify-email-banner.css',
})
export class VerifyEmailBanner {
  private readonly auth = inject(AuthService);

  readonly email = input.required<string>();

  protected readonly state = signal<'idle' | 'sending' | 'sent'>('idle');
  protected readonly error = signal<string | null>(null);

  protected resend(): void {
    this.error.set(null);
    this.state.set('sending');
    this.auth.resendVerification().subscribe({
      next: () => this.state.set('sent'),
      error: (error) => {
        this.state.set('idle');
        this.error.set(genericErrorMessage(error));
      },
    });
  }
}
