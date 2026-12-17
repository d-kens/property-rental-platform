import { Location } from '@angular/common';
import { TestBed } from '@angular/core/testing';
import { AuthPage } from '../../../testing/auth-page';

describe('UndoEmailChange', () => {
  it('waits for the person to confirm, then asks for a new password', async () => {
    const page = await AuthPage.open('/undo-email-change?token=abc');
    page.http.verify();
    expect(TestBed.inject(Location).path()).toBe('/undo-email-change');

    await page.click('Secure my account');
    const body = await page.respond('/auth/undo-email-change', { passwordResetToken: 'reset' });

    expect(body).toEqual({ token: 'abc' });
    expect(page.lastAuthorization).toBeNull();
    expect(page.success).toContain('Your account is secure.');
    expect(page.text).toContain('Choose a new password');

    await page.fill({ newPassword: 'new-secret123' });
    await page.submit();
    expect(await page.respond('/auth/reset-password', null, 204)).toEqual({
      token: 'reset',
      newPassword: 'new-secret123',
    });
  });

  it('offers a password reset when the link no longer works', async () => {
    const page = await AuthPage.open('/undo-email-change?token=old');
    await page.click('Secure my account');
    await page.respond('/auth/undo-email-change', {}, 400);

    expect(page.text).toContain('This link no longer works');
    await page.click('Reset your password');
    expect(page.router.url).toBe('/forgot-password');
  });

  it('does not offer to undo without a token', async () => {
    const page = await AuthPage.open('/undo-email-change');
    expect(page.text).toContain('This link no longer works');
  });

  it.each([
    [403, 'This account is suspended'],
    [503, "Can't reach Movanta"],
  ])('explains a %i response and allows another try', async (status, message) => {
    const page = await AuthPage.open('/undo-email-change?token=abc');
    await page.click('Secure my account');
    await page.respond('/auth/undo-email-change', {}, status);

    expect(page.failure).toContain(message);
    expect(page.text).toContain('Secure my account');
  });
});
