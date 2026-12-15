import { Component, input } from '@angular/core';

@Component({
  selector: 'app-form-alert',
  host: { role: 'alert', '[class.empty]': '!message()' },
  template: `
    @if (message()) {
      <p>{{ message() }} <ng-content /></p>
    }
  `,
  styles: `
    :host {
      display: block;
    }

    :host(.empty) {
      position: absolute;
    }

    p {
      padding: 0.625rem 0.75rem;
      border: 1px solid #f0c9c5;
      border-radius: 8px;
      background: var(--error-surface);
      color: #8c1d18;
      font-size: 0.875rem;
      line-height: 1.25rem;
    }
  `,
})
export class FormAlert {
  readonly message = input<string | null>(null);
}
