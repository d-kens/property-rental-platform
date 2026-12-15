import { Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { catchError, finalize, of } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { genericErrorMessage } from '../../core/http/problem-detail';
import { FormAlert } from '../../shared/forms/form-alert';
import { VerifyEmailBanner } from '../../shared/verify-email-banner/verify-email-banner';

@Component({
  selector: 'app-dashboard',
  imports: [RouterLink, FormAlert, VerifyEmailBanner],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.css',
})
export class Dashboard {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly user = toSignal(this.auth.currentUser().pipe(catchError(() => of(null))));
  protected readonly signingOut = signal(false);
  protected readonly error = signal<string | null>(null);

  protected signOut(): void {
    this.error.set(null);
    this.signingOut.set(true);
    this.auth
      .logout()
      .pipe(finalize(() => this.signingOut.set(false)))
      .subscribe({
        next: () => this.router.navigateByUrl('/login'),
        error: (error) => this.error.set(genericErrorMessage(error)),
      });
  }
}
