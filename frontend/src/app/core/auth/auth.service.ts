import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, firstValueFrom, map, switchMap, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  ChangeEmailRequest,
  ChangePasswordRequest,
  EmailSentResponse,
  LoginRequest,
  LoginResponse,
  PendingEmailChange,
  RegisterRequest,
  UndoEmailChangeResponse,
  UpdateProfileRequest,
  User,
} from './auth.models';

const AUTH_URL = `${environment.apiUrl}/auth`;
const REFRESH_LOCK = 'movanta-refresh';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly token = signal<string | null>(null);
  private readonly account = signal<User | null>(null);
  private readonly loadFailed = signal(false);
  private restoring: Promise<boolean> | null = null;

  readonly accessToken = this.token.asReadonly();
  readonly isSignedIn = computed(() => this.token() !== null);
  readonly user = this.account.asReadonly();
  readonly userLoadFailed = this.loadFailed.asReadonly();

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

  forgotPassword(email: string): Observable<EmailSentResponse> {
    return this.http.post<EmailSentResponse>(`${AUTH_URL}/forgot-password`, { email });
  }

  resetPassword(token: string, newPassword: string): Observable<void> {
    return this.http
      .post<void>(`${AUTH_URL}/reset-password`, { token, newPassword })
      .pipe(tap(() => this.endSession()));
  }

  verifyEmail(token: string): Observable<void> {
    return this.http.post<void>(`${AUTH_URL}/verify-email`, { token });
  }

  resendVerification(): Observable<EmailSentResponse> {
    return this.http.post<EmailSentResponse>(`${AUTH_URL}/resend-verification`, null);
  }

  loadUser(): Observable<User> {
    this.loadFailed.set(false);
    return this.http.get<User>(`${AUTH_URL}/me`).pipe(
      tap({
        next: (user) => this.account.set(user),
        error: () => this.loadFailed.set(true),
      }),
    );
  }

  updateProfile(request: UpdateProfileRequest): Observable<User> {
    return this.http
      .put<User>(`${AUTH_URL}/me`, request)
      .pipe(tap((user) => this.account.set(user)));
  }

  changePassword(request: ChangePasswordRequest): Observable<void> {
    return this.http
      .post<LoginResponse>(`${AUTH_URL}/change-password`, request)
      .pipe(map((response) => this.token.set(response.accessToken)));
  }

  changeEmail(request: ChangeEmailRequest): Observable<EmailSentResponse> {
    return this.http.post<EmailSentResponse>(`${AUTH_URL}/change-email`, request);
  }

  pendingEmailChange(): Observable<PendingEmailChange> {
    return this.http.get<PendingEmailChange>(`${AUTH_URL}/change-email`);
  }

  confirmEmailChange(token: string): Observable<void> {
    return this.http.post<void>(`${AUTH_URL}/confirm-email-change`, { token });
  }

  undoEmailChange(token: string): Observable<UndoEmailChangeResponse> {
    return this.http
      .post<UndoEmailChangeResponse>(`${AUTH_URL}/undo-email-change`, { token })
      .pipe(tap(() => this.endSession()));
  }

  deleteAccount(password: string): Observable<void> {
    return this.http
      .post<void>(`${AUTH_URL}/delete-account`, { password })
      .pipe(tap(() => this.endSession()));
  }

  logout(): Observable<void> {
    return this.http.post<void>(`${AUTH_URL}/logout`, null).pipe(tap(() => this.endSession()));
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
      this.endSession();
    }
    return this.isSignedIn();
  }

  private endSession(): void {
    this.token.set(null);
    this.account.set(null);
  }

  private oneTabAtATime(refresh: () => Promise<void>): Promise<void> {
    return navigator.locks ? navigator.locks.request(REFRESH_LOCK, refresh) : refresh();
  }
}
