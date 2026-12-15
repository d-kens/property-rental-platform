import { greetingAt } from './greeting';

describe('greetingAt', () => {
  it.each([
    ['04:59', 'Good evening'],
    ['05:00', 'Good morning'],
    ['11:59', 'Good morning'],
    ['12:00', 'Good afternoon'],
    ['17:59', 'Good afternoon'],
    ['18:00', 'Good evening'],
    ['23:59', 'Good evening'],
  ])('at %s says %s', (time, greeting) => {
    expect(greetingAt(new Date(`2026-12-15T${time}:00`))).toBe(greeting);
  });
});
