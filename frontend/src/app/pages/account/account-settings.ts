import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';

@Component({
  selector: 'app-account-settings',
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './account-settings.html',
  styleUrl: './account-settings.css',
})
export class AccountSettings {
  private readonly auth = inject(AuthService);

  protected readonly user = this.auth.user;
  protected readonly loadFailed = this.auth.userLoadFailed;
  protected readonly tabs = [
    { label: 'Profile', path: '/account' },
    { label: 'Email', path: '/account/email' },
    { label: 'Password', path: '/account/password' },
    { label: 'Delete account', path: '/account/delete' },
  ];

  protected reload(): void {
    this.auth.loadUser().subscribe({ error: () => undefined });
  }
}
