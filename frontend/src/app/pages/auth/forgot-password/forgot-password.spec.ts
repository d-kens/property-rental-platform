import { AuthPage } from '../../../testing/auth-page';

describe('ForgotPassword', () => {
  it('confirms without saying whether the account exists, and allows another try', async () => {
    const page = await AuthPage.open('/forgot-password');
    await page.fill({ email: 'jane@example.com' });
    await page.submit();

    const body = await page.respond('/api/auth/forgot-password', null, 202);

    expect(body).toEqual({ email: 'jane@example.com' });
    expect(page.text).toContain('Check your email');
    expect(page.text).toContain('If jane@example.com has a Movanta account');

    await page.click('send another link');
    expect(page.input('email').value).toBe('jane@example.com');
  });

  it('keeps the form open when the request fails', async () => {
    const page = await AuthPage.open('/forgot-password');
    await page.fill({ email: 'jane@example.com' });
    await page.submit();
    await page.respond('/api/auth/forgot-password', {}, 500);

    expect(page.text).toContain('Something went wrong on our side');
    expect(page.input('email').value).toBe('jane@example.com');
  });
});
