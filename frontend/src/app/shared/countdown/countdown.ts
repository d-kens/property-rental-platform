import { DestroyRef, Signal, computed, inject, signal } from '@angular/core';

const ONE_SECOND = 1000;

export class Countdown {
  private readonly seconds = signal(0);
  private endsAt = 0;
  private timer: ReturnType<typeof setInterval> | undefined;

  readonly running: Signal<boolean> = computed(() => this.seconds() > 0);
  readonly label: Signal<string> = computed(() => {
    const seconds = this.seconds();
    return seconds <= 60
      ? `${seconds}s`
      : `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => this.stop());
  }

  start(seconds: number): void {
    this.stop();
    this.endsAt = Date.now() + seconds * ONE_SECOND;
    this.timer = setInterval(() => this.update(), ONE_SECOND);
    this.update();
  }

  stop(): void {
    clearInterval(this.timer);
    this.seconds.set(0);
  }

  private update(): void {
    this.seconds.set(Math.max(0, Math.ceil((this.endsAt - Date.now()) / ONE_SECOND)));
    if (!this.running()) {
      clearInterval(this.timer);
    }
  }
}
