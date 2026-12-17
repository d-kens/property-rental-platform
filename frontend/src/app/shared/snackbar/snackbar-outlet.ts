import { NgTemplateOutlet } from '@angular/common';
import { Component, effect, inject } from '@angular/core';
import { Snackbar, SnackbarAction } from './snackbar';

const SUCCESS_DURATION = 6000;

@Component({
  selector: 'app-snackbar-outlet',
  imports: [NgTemplateOutlet],
  templateUrl: './snackbar-outlet.html',
  styleUrl: './snackbar-outlet.css',
})
export class SnackbarOutlet {
  private readonly snackbar = inject(Snackbar);

  protected readonly message = this.snackbar.message;

  constructor() {
    effect((onCleanup) => {
      if (this.message()?.kind === 'success') {
        const timer = setTimeout(() => this.snackbar.dismiss(), SUCCESS_DURATION);
        onCleanup(() => clearTimeout(timer));
      }
    });
  }

  protected run(action: SnackbarAction): void {
    this.snackbar.dismiss();
    action.run();
  }

  protected dismiss(): void {
    this.snackbar.dismiss();
  }
}
