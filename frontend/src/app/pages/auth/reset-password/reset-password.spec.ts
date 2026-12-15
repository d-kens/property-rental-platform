import { Location } from '@angular/common';
import { TestBed } from '@angular/core/testing';
import { AuthPage } from '../../../testing/auth-page';

describe('ResetPassword', () => {
  it('saves the password, then asks the user to sign in', async () => {
    const page = await AuthPage.open('/reset-password?token=abc');
    await page.fill({ newPassword: 'new-secret123' });
    await page.submit();

    const body = await page.respond('/api/auth/reset-password', null, 204);

    expect(body).toEqual({ token: 'abc', newPassword: 'new-secret123' });
    expect(page.router.url).toBe('/login');
    expect(page.text).toContain('Password updated. Sign in with your new password.');
  });

  it('removes the token from the address bar', async () => {
    await AuthPage.open('/reset-password?token=abc');
    expect(TestBed.inject(Location).path()).toBe('/reset-password');
  });

  it('offers a new link when the token is rejected', async () => {
    const page = await AuthPage.open('/reset-password?token=used');
    await page.fill({ newPassword: 'new-secret123' });
    await page.submit();
    await page.respond('/api/auth/reset-password', { detail: 'invalid' }, 400);

    expect(page.text).toContain('This link no longer works');
    await page.click('Send a new link');
    expect(page.router.url).toBe('/forgot-password');
  });

  it('offers a new link when the token is missing', async () => {
    const page = await AuthPage.open('/reset-password');
    expect(page.text).toContain('This link no longer works');
  });
});
