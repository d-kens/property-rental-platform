import { AuthPage } from '../../testing/auth-page';
import { JANE } from '../../testing/users';

describe('AccountSettings', () => {
  async function open(tab?: string, status = 200): Promise<AuthPage> {
    const page = await AuthPage.open('/login');
    await page.fill({ email: JANE.email, password: 'secret123' });
    await page.submit();
    await page.respond('/auth/login', { accessToken: 'first' });
    await page.respond('/auth/me', JANE, status);
    await page.click('Account settings');
    if (tab) {
      await page.click(tab);
    }
    return page;
  }

  function currentTab(page: AuthPage): string {
    return page.query('app-account-settings nav [aria-current="page"]')!.textContent!.trim();
  }

  async function changePassword(page: AuthPage): Promise<void> {
    await page.fill({ currentPassword: 'secret123', newPassword: 'new-secret123' });
    await page.submit();
  }

  it('opens on the profile tab with the current details filled in', async () => {
    const page = await open();

    expect(page.router.url).toBe('/account');
    expect(currentTab(page)).toBe('Profile');
    expect(page.query('h1')!.textContent).toBe('Account settings');
    expect(page.input('firstName').value).toBe('Jane');
    expect(page.input('lastName').value).toBe('Doe');
    expect(page.input('phoneNumber').value).toBe('0712 345 678');
    expect(page.query('#newEmail')).toBeNull();
  });

  it('gives each tab its own address', async () => {
    const page = await open('Password');
    expect(page.router.url).toBe('/account/password');
    expect(currentTab(page)).toBe('Password');
    expect(page.query('aside a[aria-current="page"]')!.textContent!.trim()).toBe(
      'Account settings',
    );
    expect(page.query('h1')!.textContent).toBe('Account settings');
    expect(page.query('#firstName')).toBeNull();

    await page.click('Delete account');
    expect(page.router.url).toBe('/account/delete');
    expect(currentTab(page)).toBe('Delete account');
  });

  it('offers to try again when the account fails to load', async () => {
    const page = await open(undefined, 500);
    expect(page.text).toContain("We couldn't load your account.");

    await page.click('Try again');
    await page.respond('/auth/me', JANE);

    expect(page.input('firstName').value).toBe('Jane');
  });

  it('saves the profile and updates the header', async () => {
    const page = await open();
    await page.fill({ firstName: 'Janet', phoneNumber: ' ' });
    await page.submit();

    const body = await page.respond('/auth/me', { ...JANE, firstName: 'Janet', phoneNumber: null });

    expect(body).toEqual({ firstName: 'Janet', lastName: 'Doe', phoneNumber: null });
    expect(page.success).toContain('Changes saved.');
    expect(page.query('.name')!.textContent).toBe('Janet');
  });

  it('does not send an invalid profile', async () => {
    const page = await open();
    await page.fill({ firstName: '', phoneNumber: '123' });
    await page.submit();

    expect(page.text).toContain('Enter your first name');
    expect(page.text).toContain('Enter a Kenyan mobile number');
    page.http.verify();
  });

  it('explains when the phone number is taken', async () => {
    const page = await open();
    await page.submit();
    await page.respond('/auth/me', { detail: 'Phone number is already registered' }, 409);

    expect(page.failure).toContain('Another account uses this phone number.');
    expect(page.input('phoneNumber').getAttribute('aria-invalid')).toBe('true');
  });

  async function openEmail(pending: string | null = null): Promise<AuthPage> {
    const page = await open('Email');
    await page.respond('/auth/change-email', { newEmail: pending });
    return page;
  }

  async function changeEmail(page: AuthPage): Promise<void> {
    await page.fill({ newEmail: 'new@example.com', currentPassword: 'secret123' });
    await page.submit();
  }

  it('sends a link to the new email and shows that it is waiting', async () => {
    const page = await openEmail();
    expect(page.router.url).toBe('/account/email');
    expect(page.text).toContain('You sign in with jane@example.com');
    expect(page.query('.pending')).toBeNull();
    await changeEmail(page);
    const body = await page.respond('/auth/change-email', { retryAfterSeconds: 60 }, 202);

    expect(body).toEqual({ newEmail: 'new@example.com', currentPassword: 'secret123' });
    expect(page.success).toContain("We've sent a link to new@example.com.");
    expect(page.query('.pending')!.textContent).toContain('new@example.com');
    expect(page.input('newEmail').value).toBe('');
    expect(page.text).toContain('You sign in with jane@example.com');
  });

  it('still shows a waiting email change after coming back', async () => {
    const page = await openEmail('new@example.com');
    expect(page.query('.pending')!.textContent).toContain('new@example.com');
  });

  it.each([
    [400, "Your current password isn't right.", 'currentPassword'],
    [409, 'Another account uses this email.', 'newEmail'],
  ])('explains a %i response to an email change', async (status, message, field) => {
    const page = await openEmail();
    await changeEmail(page);
    await page.respond('/auth/change-email', {}, status);

    expect(page.failure).toContain(message);
    expect(page.input(field).getAttribute('aria-invalid')).toBe('true');
    expect(page.query('.pending')).toBeNull();
  });

  it('says when another email change can be requested', async () => {
    const page = await openEmail();
    await changeEmail(page);
    await page.respond('/auth/change-email', { retryAfterSeconds: 90 }, 429);

    expect(page.failure).toContain('Try again in 2 minutes.');
  });

  it('does not send an invalid or unchanged email', async () => {
    const page = await openEmail();
    await page.fill({ newEmail: 'new', currentPassword: 'secret123' });
    await page.submit();
    expect(page.text).toContain('Enter a full email address');

    await page.fill({ newEmail: 'Jane@example.com' });
    await page.submit();
    expect(page.failure).toContain('This is already your email address.');
    page.http.verify();
  });

  it('changes the password and carries on with the new token', async () => {
    const page = await open('Password');
    await changePassword(page);
    const body = await page.respond('/auth/change-password', { accessToken: 'second' });

    expect(body).toEqual({ currentPassword: 'secret123', newPassword: 'new-secret123' });
    expect(page.success).toContain('Password changed.');
    expect(page.text).not.toContain('Enter your current password');
    expect(page.input('currentPassword').value).toBe('');
    expect(page.input('newPassword').value).toBe('');

    await page.click('Profile');
    await page.submit();
    await page.respond('/auth/me', JANE);
    expect(page.lastAuthorization).toBe('Bearer second');
  });

  it('explains when the current password is wrong', async () => {
    const page = await open('Password');
    await changePassword(page);
    await page.respond('/auth/change-password', { detail: 'Password is incorrect' }, 400);

    expect(page.failure).toContain("Your current password isn't right.");
    expect(page.input('currentPassword').getAttribute('aria-invalid')).toBe('true');
    expect(page.input('newPassword').value).toBe('new-secret123');
  });

  it('does not send a short new password', async () => {
    const page = await open('Password');
    await page.fill({ currentPassword: 'secret123', newPassword: 'short' });
    await page.submit();

    expect(page.text).toContain('Use at least 8 characters');
    page.http.verify();
  });

  it('says when the account is suspended', async () => {
    const page = await open('Password');
    await changePassword(page);
    await page.respond('/auth/change-password', {}, 403);

    expect(page.failure).toContain('This account is suspended');
  });

  it('deletes the account after confirming the password', async () => {
    const page = await open('Delete account');
    await page.fill({ deletePassword: 'secret123' });
    await page.submit();
    const body = await page.respond('/auth/delete-account', null, 204);

    expect(body).toEqual({ password: 'secret123' });
    expect(page.router.url).toBe('/login');
    expect(page.success).toContain('Your account has been deleted.');
  });

  it('keeps the account when the password is missing or wrong', async () => {
    const page = await open('Delete account');
    await page.submit();
    expect(page.text).toContain('Enter your password');
    page.http.verify();

    await page.fill({ deletePassword: 'wrong' });
    await page.submit();
    await page.respond('/auth/delete-account', { detail: 'Password is incorrect' }, 400);

    expect(page.failure).toContain("That password isn't right.");
    expect(page.router.url).toBe('/account/delete');
  });

  it('tells admins they cannot delete their own account', async () => {
    const page = await open('Delete account');
    await page.fill({ deletePassword: 'secret123' });
    await page.submit();
    await page.respond('/auth/delete-account', {}, 409);

    expect(page.failure).toContain("Admins can't delete their own account.");
  });
});
