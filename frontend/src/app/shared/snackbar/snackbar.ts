import { Injectable, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router } from '@angular/router';
import { filter } from 'rxjs';

export interface SnackbarAction {
  label: string;
  run: () => void;
}

export interface SnackbarMessage {
  kind: 'success' | 'failure';
  text: string;
  action?: SnackbarAction;
}

@Injectable({ providedIn: 'root' })
export class Snackbar {
  private readonly current = signal<SnackbarMessage | null>(null);

  readonly message = this.current.asReadonly();

  constructor() {
    inject(Router)
      .events.pipe(
        filter((event) => event instanceof NavigationEnd),
        takeUntilDestroyed(),
      )
      .subscribe(() => this.dismissFailure());
  }

  success(text: string): void {
    this.current.set({ kind: 'success', text });
  }

  failure(text: string, action?: SnackbarAction): void {
    this.current.set({ kind: 'failure', text, action });
  }

  dismiss(): void {
    this.current.set(null);
  }

  private dismissFailure(): void {
    if (this.current()?.kind === 'failure') {
      this.dismiss();
    }
  }
}
