import { AuthPage } from '../../testing/auth-page';
import { JANE } from '../../testing/users';

describe('Dashboard', () => {
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2026-12-15T17:55:00'));
  });

  afterEach(() => vi.useRealTimers());

  async function openDashboard(): Promise<AuthPage> {
    const page = await AuthPage.open('/login');
    await page.fill({ email: JANE.email, password: 'secret123' });
    await page.submit();
    await page.respond('/auth/login', { accessToken: 'token' });
    return page;
  }

  it('shows the date, time and a greeting by name', async () => {
    const page = await openDashboard();
    expect(page.query('.greeting')!.textContent!.trim()).toBe('Good afternoon');

    await page.respond('/auth/me', JANE);

    expect(page.query('.date')!.textContent).toBe('Tue, 15 Dec');
    expect(page.query('.time')!.textContent).toBe('17:55');
    expect(page.query('.greeting')!.textContent!.trim()).toBe('Good afternoon, Jane');
  });

  it('keeps the time and greeting up to date', async () => {
    const page = await openDashboard();
    await page.respond('/auth/me', JANE);

    vi.setSystemTime(new Date('2026-12-15T18:00:00'));

    await vi.waitFor(() => expect(page.query('.time')!.textContent).toBe('18:00'), 2000);
    expect(page.query('.greeting')!.textContent!.trim()).toBe('Good evening, Jane');
  });

  it('forgets the previous person after signing out', async () => {
    const page = await openDashboard();
    await page.respond('/auth/me', JANE);
    await page.click('Sign out');
    await page.respond('/auth/logout', null, 204);

    await page.fill({ email: 'john@example.com', password: 'secret123' });
    await page.submit();
    await page.respond('/auth/login', { accessToken: 'token' });

    expect(page.text).not.toContain('Jane');
  });
});
