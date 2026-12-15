import { DatePipe } from '@angular/common';
import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { AuthService } from '../../core/auth/auth.service';
import { greetingAt } from './greeting';

const ONE_SECOND = 1000;
const ONE_MINUTE = 60 * ONE_SECOND;

@Component({
  selector: 'app-dashboard',
  imports: [DatePipe],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.css',
})
export class Dashboard {
  private readonly user = inject(AuthService).user;

  protected readonly minute = signal(currentMinute());
  protected readonly greeting = computed(() => {
    const greeting = greetingAt(new Date(this.minute()));
    const user = this.user();
    return user ? `${greeting}, ${user.firstName}` : greeting;
  });

  constructor() {
    const clock = setInterval(() => this.minute.set(currentMinute()), ONE_SECOND);
    inject(DestroyRef).onDestroy(() => clearInterval(clock));
  }
}

function currentMinute(): number {
  return Math.floor(Date.now() / ONE_MINUTE) * ONE_MINUTE;
}
