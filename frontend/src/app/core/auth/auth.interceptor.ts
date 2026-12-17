import { HttpErrorResponse, HttpInterceptorFn, HttpRequest } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, from, switchMap, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AuthService } from './auth.service';

const PUBLIC_URLS = [
  'register',
  'login',
  'refresh',
  'logout',
  'forgot-password',
  'reset-password',
  'verify-email',
  'confirm-email-change',
  'undo-email-change',
].map((path) => `${environment.apiUrl}/auth/${path}`);

export const authInterceptor: HttpInterceptorFn = (request, next) => {
  if (!request.url.startsWith(`${environment.apiUrl}/`) || PUBLIC_URLS.includes(request.url)) {
    return next(request);
  }

  const auth = inject(AuthService);
  const router = inject(Router);
  return next(withToken(request, auth.accessToken())).pipe(
    catchError((error: unknown) => {
      if (!(error instanceof HttpErrorResponse) || error.status !== 401) {
        return throwError(() => error);
      }
      return from(auth.restoreSession()).pipe(
        switchMap((restored) => {
          if (restored) {
            return next(withToken(request, auth.accessToken()));
          }
          router.navigateByUrl('/login', { state: { sessionEnded: true } });
          return throwError(() => error);
        }),
      );
    }),
  );
};

function withToken(request: HttpRequest<unknown>, token: string | null): HttpRequest<unknown> {
  return token ? request.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : request;
}
