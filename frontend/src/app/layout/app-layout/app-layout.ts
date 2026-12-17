import { Component, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, NavigationEnd, Router, RouterLink, RouterOutlet } from '@angular/router';
import { filter, finalize, map, startWith } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { genericErrorMessage } from '../../core/http/problem-detail';
import { Snackbar } from '../../shared/snackbar/snackbar';
import { VerifyEmailBanner } from '../../shared/verify-email-banner/verify-email-banner';
import { NAV_ITEMS } from './nav-items';
import { SideNav } from './side-nav';

const SIDEBAR_MIN_WIDTH = '(min-width: 64rem)';

@Component({
  selector: 'app-layout',
  imports: [RouterLink, RouterOutlet, SideNav, VerifyEmailBanner],
  templateUrl: './app-layout.html',
  styleUrl: './app-layout.css',
  host: {
    '(document:visibilitychange)': 'checkVerification()',
    '(window:resize)': 'closeMisplacedMenus()',
  },
})
export class AppLayout {
  private readonly auth = inject(AuthService);
  private readonly snackbar = inject(Snackbar);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  private readonly accountMenu = viewChild.required<ElementRef<HTMLElement>>('accountMenu');
  private readonly mobileMenu = viewChild.required<ElementRef<HTMLDialogElement>>('mobileMenu');

  protected readonly user = this.auth.user;
  protected readonly hasMenu = NAV_ITEMS.length > 0;
  protected readonly initials = computed(() => {
    const user = this.user();
    return user ? `${user.firstName.charAt(0)}${user.lastName.charAt(0)}`.toUpperCase() : '';
  });
  protected readonly heading = toSignal(
    this.router.events.pipe(
      filter((event) => event instanceof NavigationEnd),
      startWith(null),
      map(() => this.route.snapshot.firstChild?.data['heading'] as string | undefined),
    ),
  );
  protected readonly signingOut = signal(false);

  constructor() {
    this.loadUser();
  }

  protected checkVerification(): void {
    if (document.visibilityState === 'visible' && this.user()?.emailVerified === false) {
      this.loadUser();
    }
  }

  protected closeMisplacedMenus(): void {
    this.accountMenu().nativeElement.hidePopover();
    if (window.matchMedia(SIDEBAR_MIN_WIDTH).matches) {
      this.mobileMenu().nativeElement.close();
    }
  }

  protected placeAccountMenu(button: HTMLElement, menu: HTMLElement): void {
    const { bottom, right } = button.getBoundingClientRect();
    menu.style.top = `${bottom + 8}px`;
    menu.style.right = `${document.documentElement.clientWidth - right}px`;
  }

  protected closeOnBackdrop(event: MouseEvent, menu: HTMLDialogElement): void {
    if (event.target === menu) {
      menu.close();
    }
  }

  protected signOut(): void {
    this.snackbar.dismiss();
    this.signingOut.set(true);
    this.auth
      .logout()
      .pipe(finalize(() => this.signingOut.set(false)))
      .subscribe({
        next: () => this.router.navigateByUrl('/login'),
        error: (error) => this.snackbar.failure(genericErrorMessage(error)),
      });
  }

  private loadUser(): void {
    this.auth.loadUser().subscribe({ error: () => undefined });
  }
}
