import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterOutlet } from '@angular/router';
import { filter, map, take } from 'rxjs';
import { SnackbarOutlet } from './shared/snackbar/snackbar-outlet';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, SnackbarOutlet],
  template: `
    @if (!ready()) {
      <p class="logo" role="status" aria-label="Loading Movanta">movanta<span>.</span></p>
    }
    <router-outlet />
    <app-snackbar-outlet />
  `,
  styles: `
    p {
      position: fixed;
      inset: 0;
      display: grid;
      grid-auto-flow: column;
      place-content: center;
      animation: appear 200ms 400ms backwards;
    }

    @keyframes appear {
      from {
        opacity: 0;
      }
    }
  `,
})
export class App {
  protected readonly ready = toSignal(
    inject(Router).events.pipe(
      filter((event) => event instanceof NavigationEnd),
      take(1),
      map(() => true),
    ),
    { initialValue: false },
  );
}
