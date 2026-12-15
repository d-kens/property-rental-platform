import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, firstValueFrom, map, switchMap, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import { LoginRequest, LoginResponse, RegisterRequest, User } from './auth.models';

const AUTH_URL = `${environment.apiUrl}/auth`;
const REFRESH_LOCK = 'movanta-refresh';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly token = signal<string | null>(null);
  private restoring: Promise<boolean> | null = null;

  readonly accessToken = this.token.asReadonly();
  readonly isSignedIn = computed(() => this.token() !== null);

  login(request: LoginRequest): Observable<void> {
    return this.http
      .post<LoginResponse>(`${AUTH_URL}/login`, request)
      .pipe(map((response) => this.token.set(response.accessToken)));
  }

  register(request: RegisterRequest): Observable<void> {
    const { email, password } = request;
    return this.http
      .post(`${AUTH_URL}/register`, request)
      .pipe(switchMap(() => this.login({ email, password })));
  }

  forgotPassword(email: string): Observable<void> {
    return this.http.post<void>(`${AUTH_URL}/forgot-password`, { email });
  }

  resetPassword(token: string, newPassword: string): Observable<void> {
    return this.http
      .post<void>(`${AUTH_URL}/reset-password`, { token, newPassword })
      .pipe(tap(() => this.token.set(null)));
  }

  verifyEmail(token: string): Observable<void> {
    return this.http.post<void>(`${AUTH_URL}/verify-email`, { token });
  }

  resendVerification(): Observable<void> {
    return this.http.post<void>(`${AUTH_URL}/resend-verification`, null);
  }

  currentUser(): Observable<User> {
    return this.http.get<User>(`${AUTH_URL}/me`);
  }

  logout(): Observable<void> {
    return this.http.post<void>(`${AUTH_URL}/logout`, null).pipe(tap(() => this.token.set(null)));
  }

  restoreSession(): Promise<boolean> {
    this.restoring ??= this.refresh().finally(() => (this.restoring = null));
    return this.restoring;
  }

  private async refresh(): Promise<boolean> {
    try {
      await this.oneTabAtATime(async () => {
        const response = await firstValueFrom(
          this.http.post<LoginResponse>(`${AUTH_URL}/refresh`, null),
        );
        this.token.set(response.accessToken);
      });
    } catch {
      this.token.set(null);
    }
    return this.isSignedIn();
  }

  private oneTabAtATime(refresh: () => Promise<void>): Promise<void> {
    return navigator.locks ? navigator.locks.request(REFRESH_LOCK, refresh) : refresh();
  }
}
