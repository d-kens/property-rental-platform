import { environment } from '../../../../environments/environment';
import { AuthPage } from '../../../testing/auth-page';

const JANE = {
  firstName: 'Jane',
  lastName: 'Doe',
  email: 'jane@example.com',
  password: 'secret123',
};

describe('Register', () => {
  it('creates the account and signs in', async () => {
    const page = await AuthPage.open('/register');
    await page.fill(JANE);
    await page.submit();

    const body = await page.respond('/auth/register', { id: 1 }, 201);
    await page.respond('/auth/login', { accessToken: 'token' });

    expect(body).toEqual({ ...JANE, phoneNumber: null });
    expect(page.router.url).toBe('/dashboard');
  });

  it.each([
    ['0712 345 678', true],
    ['+254712345678', true],
    ['0112-345-678', true],
    ['0812345678', false],
    ['12345', false],
  ])('checks the phone number %s', async (phoneNumber, accepted) => {
    const page = await AuthPage.open('/register');
    await page.fill({ ...JANE, phoneNumber });
    await page.submit();

    expect(page.http.match(`${environment.apiUrl}/auth/register`)).toHaveLength(accepted ? 1 : 0);
    expect(page.text.includes('Enter a Kenyan mobile number')).toBe(!accepted);
  });

  it('leads existing users to sign in', async () => {
    const page = await AuthPage.open('/register');
    await page.click('Sign in');
    expect(page.router.url).toBe('/login');
  });

  it('rejects a short password', async () => {
    const page = await AuthPage.open('/register');
    await page.fill({ ...JANE, password: 'short' });
    await page.submit();

    expect(page.text).toContain('Use at least 8 characters');
    page.http.verify();
  });

  it('offers sign in with the email filled when it is taken', async () => {
    const page = await AuthPage.open('/register');
    await page.fill(JANE);
    await page.submit();
    await page.respond('/auth/register', { detail: 'Email is already registered' }, 409);

    expect(page.failure).toContain('This email already has an account.');
    expect(page.input('email').getAttribute('aria-invalid')).toBe('true');

    await page.click('Sign in instead');
    expect(page.router.url).toBe('/login');
    expect(page.input('email').value).toBe('jane@example.com');
  });

  it('marks the phone number when it is taken', async () => {
    const page = await AuthPage.open('/register');
    await page.fill({ ...JANE, phoneNumber: '0712345678' });
    await page.submit();
    await page.respond('/auth/register', { detail: 'Phone number is already registered' }, 409);

    expect(page.failure).toContain('Another account uses this phone number');
    expect(page.input('phoneNumber').getAttribute('aria-invalid')).toBe('true');
  });
});
