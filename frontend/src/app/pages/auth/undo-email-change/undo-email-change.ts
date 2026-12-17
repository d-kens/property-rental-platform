import { Location } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { genericErrorMessage, statusOf } from '../../../core/http/problem-detail';
import { Snackbar } from '../../../shared/snackbar/snackbar';
import { StatusIcon } from '../../../shared/status-icon/status-icon';

@Component({
  selector: 'app-undo-email-change',
  imports: [RouterLink, StatusIcon],
  templateUrl: './undo-email-change.html',
})
export class UndoEmailChange {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly snackbar = inject(Snackbar);
  private readonly token = inject(ActivatedRoute).snapshot.queryParamMap.get('token');

  protected readonly linkInvalid = signal(!this.token);
  protected readonly submitting = signal(false);

  constructor() {
    if (this.token) {
      inject(Location).replaceState('/undo-email-change');
    }
  }

  protected undo(): void {
    if (this.submitting() || !this.token) {
      return;
    }
    this.snackbar.dismiss();
    this.submitting.set(true);
    this.auth
      .undoEmailChange(this.token)
      .pipe(finalize(() => this.submitting.set(false)))
      .subscribe({
        next: ({ passwordResetToken }) => {
          this.snackbar.success('Your account is secure. Choose a new password to sign in again.');
          this.router.navigate(['/reset-password'], {
            queryParams: { token: passwordResetToken },
            replaceUrl: true,
          });
        },
        error: (error) => this.showError(error),
      });
  }

  private showError(error: unknown): void {
    const status = statusOf(error);
    if (status === 400) {
      this.linkInvalid.set(true);
    } else if (status === 403) {
      this.snackbar.failure("This account is suspended, so you can't make changes.");
    } else {
      this.snackbar.failure(genericErrorMessage(error));
    }
  }
}
