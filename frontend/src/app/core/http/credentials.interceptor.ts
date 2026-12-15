import { HttpInterceptorFn } from '@angular/common/http';
import { environment } from '../../../environments/environment';

export const credentialsInterceptor: HttpInterceptorFn = (request, next) =>
  next(
    request.url.startsWith(`${environment.apiUrl}/`)
      ? request.clone({ withCredentials: true })
      : request,
  );
