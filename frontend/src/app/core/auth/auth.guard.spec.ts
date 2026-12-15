import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { environment } from '../../../environments/environment';
import { routes } from '../../app.routes';

describe('authGuard', () => {
  async function visitHome(status: number): Promise<string> {
    TestBed.configureTestingModule({
      providers: [provideRouter(routes), provideHttpClient(), provideHttpClientTesting()],
    });
    const router = TestBed.inject(Router);
    const navigation = router.navigateByUrl('/');
    const http = TestBed.inject(HttpTestingController);
    const request = await vi.waitFor(() => http.expectOne(`${environment.apiUrl}/auth/refresh`));
    request.flush({ accessToken: 'token' }, { status, statusText: 'status' });
    await navigation;
    http.verify();
    return router.url;
  }

  it('restores the session from the refresh cookie', async () => {
    expect(await visitHome(200)).toBe('/dashboard');
  });

  it('sends signed-out visitors to the sign in page', async () => {
    expect(await visitHome(401)).toBe('/login');
  });
});
