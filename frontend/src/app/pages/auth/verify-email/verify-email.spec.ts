import { Location } from '@angular/common';
import { TestBed } from '@angular/core/testing';
import { AuthPage } from '../../../testing/auth-page';

describe('VerifyEmail', () => {
  it('verifies the address and removes the token from the address bar', async () => {
    const page = await AuthPage.open('/verify-email?token=abc');
    expect(page.text).toContain('Verifying your email…');
    expect(TestBed.inject(Location).path()).toBe('/verify-email');

    const body = await page.respond('/auth/verify-email', null, 204);

    expect(body).toEqual({ token: 'abc' });
    expect(page.text).toContain('Email verified');
  });

  it('explains how to get a new link when it has expired', async () => {
    const page = await AuthPage.open('/verify-email?token=old');
    await page.respond('/auth/verify-email', { detail: 'invalid' }, 400);

    expect(page.text).toContain('This link no longer works');
  });

  it('does not call the server without a token', async () => {
    const page = await AuthPage.open('/verify-email');

    expect(page.text).toContain('This link no longer works');
    page.http.verify();
  });

  it('can try again when the server is unreachable', async () => {
    const page = await AuthPage.open('/verify-email?token=abc');
    await page.respond('/auth/verify-email', {}, 503);
    expect(page.text).toContain("Can't reach Movanta");

    await page.click('Try again');
    await page.respond('/auth/verify-email', null, 204);
    expect(page.text).toContain('Email verified');
  });
});
