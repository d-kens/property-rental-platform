import { AuthPage } from '../../../testing/auth-page';

describe('Login', () => {
  it('signs in and opens the home page', async () => {
    const page = await AuthPage.open('/login');
    await page.fill({ email: 'jane@example.com', password: 'secret123' });
    await page.submit();

    const body = await page.respond('/api/auth/login', { accessToken: 'token' });

    expect(body).toEqual({ email: 'jane@example.com', password: 'secret123' });
    expect(page.router.url).toBe('/');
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
    await page.respond('/api/auth/login', {}, status);

    expect(page.text).toContain(message);
    expect(page.router.url).toBe('/login');
  });

  it('shows and hides the password', async () => {
    const page = await AuthPage.open('/login');
    await page.click('Show');
    expect(page.input('password').type).toBe('text');
    await page.click('Hide');
    expect(page.input('password').type).toBe('password');
  });
});
