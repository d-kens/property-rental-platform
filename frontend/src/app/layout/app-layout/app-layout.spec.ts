import { AuthPage } from '../../testing/auth-page';
import { JANE } from '../../testing/users';
import { NAV_ITEMS } from './nav-items';

describe('AppLayout', () => {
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
    await page.respond('/auth/resend-verification', { retryAfterSeconds: 60 }, 202);

    expect(page.text).toContain("We've sent another link to jane@example.com.");
    expect(page.text).toContain('Send again in 60s');
  });

  it('says how long to wait when a link was sent recently', async () => {
    const page = await signIn();
    await page.respond('/auth/me', JANE);
    await page.click('Send again');
    await page.respond('/auth/resend-verification', { retryAfterSeconds: 40 }, 429);

    expect(page.text).toContain('We sent a link to jane@example.com recently.');
    expect(page.text).toContain('Send again in 40s');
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

  it('shows the page heading and who is signed in', async () => {
    const page = await signIn();
    await page.respond('/auth/me', JANE);

    expect(page.query('h1')!.textContent).toBe('Dashboard');
    expect(page.query('nav')).toBeNull();
    expect(page.query('[aria-label="Open menu"]')).toBeNull();
    expect(page.query('.avatar')!.textContent!.trim()).toBe('JD');
    expect(page.query('.account-menu')!.textContent).toContain('Jane Doe');
    expect(page.query('.account-menu')!.textContent).toContain('jane@example.com');
  });

  it('lists menu items, and opens and closes them on phones', async () => {
    NAV_ITEMS.push({ label: 'Example', path: '/dashboard', icon: 'M4 4h16' });
    onTestFinished(() => void NAV_ITEMS.pop());
    const page = await signIn();
    await page.respond('/auth/me', JANE);
    expect(page.query('aside a[aria-current="page"]')!.textContent!.trim()).toBe('Example');
    const dialog = page.query('dialog') as HTMLDialogElement;
    dialog.showModal = () => dialog.setAttribute('open', '');
    dialog.close = () => dialog.removeAttribute('open');

    await page.click('Open menu');
    expect(dialog.hasAttribute('open')).toBe(true);

    dialog.querySelector<HTMLElement>('nav a')!.click();
    await page.settle();
    expect(dialog.hasAttribute('open')).toBe(false);
  });

  it('signs out', async () => {
    const page = await signIn();
    await page.respond('/auth/me', JANE);
    await page.click('Sign out');
    await page.respond('/auth/logout', null, 204);

    expect(page.router.url).toBe('/login');
  });

  it('explains when signing out fails', async () => {
    const page = await signIn();
    await page.respond('/auth/me', JANE);
    await page.click('Sign out');
    await page.respond('/auth/logout', {}, 500);

    expect(page.query('.account-menu')!.textContent).toContain('Something went wrong on our side');
    expect(page.router.url).toBe('/dashboard');
  });

  it('still works when the account details fail to load', async () => {
    const page = await signIn();
    await page.respond('/auth/me', {}, 500);

    expect(page.query('h1')!.textContent).toBe('Dashboard');
    expect(page.query('.avatar svg')).not.toBeNull();
    expect(page.text).toContain('Sign out');
  });

  it('removes the banner when the email was verified in another tab', async () => {
    const page = await signIn();
    await page.respond('/auth/me', JANE);
    expect(page.text).toContain('Verify your email');

    document.dispatchEvent(new Event('visibilitychange'));
    await page.respond('/auth/me', { ...JANE, emailVerified: true });

    expect(page.text).not.toContain('Verify your email');
  });

  it('does not keep checking once the email is verified', async () => {
    const page = await signIn();
    await page.respond('/auth/me', { ...JANE, emailVerified: true });

    document.dispatchEvent(new Event('visibilitychange'));
    page.http.verify();
  });

  it('asks people to sign in again when their session has ended', async () => {
    const page = await signIn();
    await page.respond('/auth/me', {}, 401);
    await page.respond('/auth/refresh', {}, 401);

    expect(page.router.url).toBe('/login');
    expect(page.text).toContain('Your session has ended');
  });

  it.each(['/login', '/register'])('keeps signed-in people away from %s', async (url) => {
    const page = await signIn();
    await page.respond('/auth/me', JANE);
    await page.router.navigateByUrl(url);

    expect(page.router.url).toBe('/dashboard');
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
