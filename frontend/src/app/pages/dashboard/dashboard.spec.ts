import { AuthPage } from '../../testing/auth-page';
import { JANE } from '../../testing/users';

describe('Dashboard', () => {
  async function signIn(): Promise<AuthPage> {
    const page = await AuthPage.open('/login');
    await page.fill({ email: JANE.email, password: 'secret123' });
    await page.submit();
    await page.respond('/auth/login', { accessToken: 'first' });
    return page;
  }

  it('asks unverified users to verify and sends another link', async () => {
    const page = await signIn();
    await page.respond('/auth/me', JANE);
    expect(page.lastAuthorization).toBe('Bearer first');
    expect(page.text).toContain('Open the link we sent to jane@example.com.');

    await page.click('Send again');
    await page.respond('/auth/resend-verification', null, 202);

    expect(page.text).toContain("We've sent another link to jane@example.com.");
  });

  it('keeps the button when sending fails', async () => {
    const page = await signIn();
    await page.respond('/auth/me', JANE);
    await page.click('Send again');
    await page.respond('/auth/resend-verification', {}, 500);

    expect(page.text).toContain('Something went wrong on our side');
    expect(page.text).toContain('Send again');
  });

  it('hides the banner from verified users', async () => {
    const page = await signIn();
    await page.respond('/auth/me', { ...JANE, emailVerified: true });

    expect(page.text).not.toContain('Verify your email');
  });

  it('renews an expired access token and retries', async () => {
    const page = await signIn();
    await page.respond('/auth/me', {}, 401);
    await page.respond('/auth/refresh', { accessToken: 'second' });
    expect(page.lastAuthorization).toBeNull();
    await page.respond('/auth/me', JANE);

    expect(page.lastAuthorization).toBe('Bearer second');
    expect(page.text).toContain('Verify your email');
  });
});
