import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

export const authGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const loginPage = inject(Router).createUrlTree(['/login']);
  return auth.isSignedIn() || (await auth.restoreSession()) || loginPage;
};
