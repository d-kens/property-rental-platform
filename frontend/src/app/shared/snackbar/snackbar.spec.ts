import { AuthPage } from '../../testing/auth-page';

describe('Snackbar', () => {
  afterEach(() => vi.useRealTimers());

  async function failToSignIn(): Promise<AuthPage> {
    const page = await AuthPage.open('/login');
    await page.fill({ email: 'jane@example.com', password: 'secret123' });
    await page.submit();
    await page.respond('/auth/login', {}, 500);
    expect(page.failure).toContain('Something went wrong on our side');
    return page;
  }

  async function resetPassword(): Promise<AuthPage> {
    const page = await AuthPage.open('/reset-password?token=abc');
    await page.fill({ newPassword: 'new-secret123' });
    await page.submit();
    return page;
  }

  it('can be dismissed', async () => {
    const page = await failToSignIn();
    await page.click('Dismiss message');
    expect(page.failure).toBe('');
  });

  it('clears a failure when the person tries again', async () => {
    const page = await failToSignIn();
    await page.submit();
    expect(page.failure).toBe('');
  });

  it('clears a failure when the person leaves the page', async () => {
    const page = await failToSignIn();
    await page.click('Create an account');
    expect(page.failure).toBe('');
  });

  it('hides success messages after a while', async () => {
    const page = await resetPassword();
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
    await page.respond('/auth/reset-password', null, 204);
    expect(page.router.url).toBe('/login');
    expect(page.success).toContain('Password updated.');

    await vi.advanceTimersByTimeAsync(6000);
    await page.settle();
    expect(page.success).toBe('');
  });
});
