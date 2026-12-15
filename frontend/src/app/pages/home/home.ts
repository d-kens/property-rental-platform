import { Component, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { finalize } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { genericErrorMessage } from '../../core/http/problem-detail';
import { FormAlert } from '../../shared/forms/form-alert';

@Component({
  selector: 'app-home',
  imports: [FormAlert],
  template: `
    <h1>You're signed in</h1>
    <div class="form">
      <app-form-alert [message]="error()" />
      <button type="button" class="button" [disabled]="signingOut()" (click)="signOut()">
        {{ signingOut() ? 'Signing out…' : 'Sign out' }}
      </button>
    </div>
  `,
})
export class Home {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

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
