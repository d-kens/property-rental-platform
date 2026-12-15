import { AuthPage } from '../../../testing/auth-page';

describe('ForgotPassword', () => {
  it('confirms without saying whether the account exists, and allows another try', async () => {
    const page = await AuthPage.open('/forgot-password');
    await page.fill({ email: 'jane@example.com' });
    await page.submit();

    const body = await page.respond('/auth/forgot-password', null, 202);

    expect(body).toEqual({ email: 'jane@example.com' });
    expect(page.text).toContain('Check your email');
    expect(page.text).toContain('If this address has an account');
    expect(page.text).toContain('jane@example.com');

    await page.click('Change');
    expect(page.input('email').value).toBe('jane@example.com');
  });

  it('sends another link to the same address', async () => {
    const page = await AuthPage.open('/forgot-password');
    await page.fill({ email: 'jane@example.com' });
    await page.submit();
    await page.respond('/auth/forgot-password', null, 202);

    await page.click('Send another link');
    const body = await page.respond('/auth/forgot-password', null, 202);

    expect(body).toEqual({ email: 'jane@example.com' });
    expect(page.text).toContain('Link sent again');
  });

  it('explains when another link could not be sent', async () => {
    const page = await AuthPage.open('/forgot-password');
    await page.fill({ email: 'jane@example.com' });
    await page.submit();
    await page.respond('/auth/forgot-password', null, 202);

    await page.click('Send another link');
    await page.respond('/auth/forgot-password', {}, 500);

    expect(page.text).toContain('Something went wrong on our side');
    expect(page.text).toContain('Check your email');
  });

  it('keeps the form open when the request fails', async () => {
    const page = await AuthPage.open('/forgot-password');
    await page.fill({ email: 'jane@example.com' });
    await page.submit();
    await page.respond('/auth/forgot-password', {}, 500);

    expect(page.text).toContain('Something went wrong on our side');
    expect(page.input('email').value).toBe('jane@example.com');
  });
});
