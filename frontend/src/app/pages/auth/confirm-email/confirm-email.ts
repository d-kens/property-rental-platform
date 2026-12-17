import { Location } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { genericErrorMessage, statusOf } from '../../../core/http/problem-detail';
import { StatusIcon } from '../../../shared/status-icon/status-icon';

type State = 'confirming' | 'confirmed' | 'invalid' | 'taken' | 'suspended' | 'failed';

@Component({
  selector: 'app-confirm-email',
  imports: [RouterLink, StatusIcon],
  templateUrl: './confirm-email.html',
})
export class ConfirmEmail {
  private readonly auth = inject(AuthService);
  private readonly token = inject(ActivatedRoute).snapshot.queryParamMap.get('token');

  protected readonly state = signal<State>('confirming');
  protected readonly error = signal('');

  constructor() {
    if (this.token) {
      inject(Location).replaceState('/confirm-email');
    }
    this.confirm();
  }

  protected confirm(): void {
    if (!this.token) {
      this.state.set('invalid');
      return;
    }

    this.state.set('confirming');
    this.auth.confirmEmailChange(this.token).subscribe({
      next: () => this.state.set('confirmed'),
      error: (error) => this.showError(error),
    });
  }

  private showError(error: unknown): void {
    switch (statusOf(error)) {
      case 400:
        this.state.set('invalid');
        break;
      case 403:
        this.state.set('suspended');
        break;
      case 409:
        this.state.set('taken');
        break;
      default:
        this.error.set(genericErrorMessage(error));
        this.state.set('failed');
    }
  }
}
