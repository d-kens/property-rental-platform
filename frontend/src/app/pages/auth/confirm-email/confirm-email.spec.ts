import { Location } from '@angular/common';
import { TestBed } from '@angular/core/testing';
import { AuthPage } from '../../../testing/auth-page';

describe('ConfirmEmail', () => {
  it('changes the email and removes the token from the address bar', async () => {
    const page = await AuthPage.open('/confirm-email?token=abc');
    expect(page.text).toContain('Confirming your new email…');
    expect(TestBed.inject(Location).path()).toBe('/confirm-email');

    const body = await page.respond('/auth/confirm-email-change', null, 204);

    expect(body).toEqual({ token: 'abc' });
    expect(page.lastAuthorization).toBeNull();
    expect(page.text).toContain('Email changed');
  });

  it.each([
    [400, 'This link no longer works'],
    [403, 'Your account is suspended'],
    [409, 'This email is already in use'],
  ])('explains a %i response', async (status, message) => {
    const page = await AuthPage.open('/confirm-email?token=abc');
    await page.respond('/auth/confirm-email-change', {}, status);

    expect(page.text).toContain(message);
  });

  it('does not call the server without a token', async () => {
    const page = await AuthPage.open('/confirm-email');

    expect(page.text).toContain('This link no longer works');
    page.http.verify();
  });

  it('can try again when the server is unreachable', async () => {
    const page = await AuthPage.open('/confirm-email?token=abc');
    await page.respond('/auth/confirm-email-change', {}, 503);
    expect(page.text).toContain("Can't reach Movanta");

    await page.click('Try again');
    await page.respond('/auth/confirm-email-change', null, 204);
    expect(page.text).toContain('Email changed');
  });
});
