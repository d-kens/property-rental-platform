import { TestBed } from '@angular/core/testing';
import { Countdown } from './countdown';

describe('Countdown', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  function countdown(): Countdown {
    return TestBed.runInInjectionContext(() => new Countdown());
  }

  it('counts down to zero', () => {
    const wait = countdown();
    expect(wait.running()).toBe(false);

    wait.start(60);
    expect(wait.label()).toBe('60s');

    vi.advanceTimersByTime(1000);
    expect(wait.label()).toBe('59s');

    vi.advanceTimersByTime(59_000);
    expect(wait.running()).toBe(false);
    expect(vi.getTimerCount()).toBe(0);
  });

  it('shows minutes for long waits', () => {
    const wait = countdown();
    wait.start(605);
    expect(wait.label()).toBe('10:05');
  });

  it('can be stopped', () => {
    const wait = countdown();
    wait.start(60);
    wait.stop();
    expect(wait.running()).toBe(false);
    expect(vi.getTimerCount()).toBe(0);
  });
});
