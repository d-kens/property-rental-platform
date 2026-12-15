import { Location } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { genericErrorMessage, statusOf } from '../../../core/http/problem-detail';
import { FormAlert } from '../../../shared/forms/form-alert';
import { StatusIcon } from '../../../shared/status-icon/status-icon';

@Component({
  selector: 'app-verify-email',
  imports: [RouterLink, FormAlert, StatusIcon],
  templateUrl: './verify-email.html',
})
export class VerifyEmail {
  private readonly auth = inject(AuthService);
  private readonly token = inject(ActivatedRoute).snapshot.queryParamMap.get('token');

  protected readonly state = signal<'verifying' | 'verified' | 'invalid' | 'failed'>('verifying');
  protected readonly error = signal<string | null>(null);

  constructor() {
    if (this.token) {
      inject(Location).replaceState('/verify-email');
    }
    this.verify();
  }

  protected verify(): void {
    if (!this.token) {
      this.state.set('invalid');
      return;
    }

    this.state.set('verifying');
    this.auth.verifyEmail(this.token).subscribe({
      next: () => this.state.set('verified'),
      error: (error) => {
        if (statusOf(error) === 400) {
          this.state.set('invalid');
          return;
        }
        this.error.set(genericErrorMessage(error));
        this.state.set('failed');
      },
    });
  }
}
