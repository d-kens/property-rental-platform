import { Component, input } from '@angular/core';

@Component({
  selector: 'app-status-icon',
  host: { 'aria-hidden': 'true' },
  template: `
    <svg viewBox="0 0 24 24">
      @switch (name()) {
        @case ('mail') {
          <rect x="3" y="5" width="18" height="14" rx="2.5" />
          <path d="m3.5 7.5 8.5 6 8.5-6" />
        }
        @case ('check') {
          <path d="m5 12.5 4.5 4.5L19 7.5" />
        }
        @case ('problem') {
          <circle cx="12" cy="12" r="9" />
          <path d="M12 7.5v5.5M12 16.4v.1" />
        }
      }
    </svg>
  `,
  styles: `
    :host {
      display: grid;
      width: 3rem;
      height: 3rem;
      margin-bottom: 1.25rem;
      place-items: center;
      border-radius: 12px;
      background: var(--brand-tint);
    }

    svg {
      width: 1.5rem;
      fill: none;
      stroke: var(--brand);
      stroke-width: 1.75;
      stroke-linecap: round;
      stroke-linejoin: round;
    }
  `,
})
export class StatusIcon {
  readonly name = input.required<'mail' | 'check' | 'problem'>();
}
