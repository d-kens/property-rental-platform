import { AuthPage } from '../../../testing/auth-page';
import { JANE } from '../../../testing/users';

describe('Login', () => {
  it('signs in and opens the dashboard', async () => {
    const page = await AuthPage.open('/login');
    await page.fill({ email: 'jane@example.com', password: 'secret123' });
    await page.submit();

    const body = await page.respond('/auth/login', { accessToken: 'token' });

    expect(body).toEqual({ email: 'jane@example.com', password: 'secret123' });
    expect(page.router.url).toBe('/dashboard');
    await page.respond('/auth/me', JANE);
    page.http.verify();
  });

  it('asks for missing details without calling the server', async () => {
    const page = await AuthPage.open('/login');
    await page.submit();

    expect(page.text).toContain('Enter your email address');
    expect(page.text).toContain('Enter your password');
    page.http.verify();
  });

  it.each([
    [401, "That email and password don't match"],
    [403, 'This account is suspended'],
    [500, 'Something went wrong on our side'],
    [502, "Can't reach Movanta"],
    [504, "Can't reach Movanta"],
  ])('explains a %i response', async (status, message) => {
    const page = await AuthPage.open('/login');
    await page.fill({ email: 'jane@example.com', password: 'secret123' });
    await page.submit();
    await page.respond('/auth/login', {}, status);

    expect(page.failure).toContain(message);
    expect(page.router.url).toBe('/login');
  });

  it('leads new people to sign up', async () => {
    const page = await AuthPage.open('/login');
    await page.click('Create an account');
    expect(page.router.url).toBe('/register');
  });

  it('shows and hides the password', async () => {
    const page = await AuthPage.open('/login');
    expect(page.text).not.toContain('Show');
    await page.fill({ password: 'secret123' });
    await page.click('Show');
    expect(page.input('password').type).toBe('text');
    await page.click('Hide');
    expect(page.input('password').type).toBe('password');
  });
});
