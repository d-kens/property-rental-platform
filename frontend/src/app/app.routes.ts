import { Routes } from '@angular/router';
import { authGuard } from './core/auth/auth.guard';
import { guestGuard } from './core/auth/guest.guard';
import { AppLayout } from './layout/app-layout/app-layout';
import { AuthLayout } from './layout/auth-layout/auth-layout';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
  {
    path: '',
    component: AppLayout,
    canActivate: [authGuard],
    children: [
      {
        path: 'dashboard',
        title: 'Dashboard | Movanta',
        data: { heading: 'Dashboard' },
        loadComponent: () => import('./pages/dashboard/dashboard').then((m) => m.Dashboard),
      },
      {
        path: 'account',
        title: 'Account settings | Movanta',
        data: { heading: 'Account settings' },
        loadComponent: () =>
          import('./pages/account/account-settings').then((m) => m.AccountSettings),
        children: [
          {
            path: '',
            pathMatch: 'full',
            loadComponent: () =>
              import('./pages/account/profile-form/profile-form').then((m) => m.ProfileForm),
          },
          {
            path: 'email',
            title: 'Change email | Movanta',
            loadComponent: () =>
              import('./pages/account/email-form/email-form').then((m) => m.EmailForm),
          },
          {
            path: 'password',
            title: 'Change password | Movanta',
            loadComponent: () =>
              import('./pages/account/password-form/password-form').then((m) => m.PasswordForm),
          },
          {
            path: 'delete',
            title: 'Delete account | Movanta',
            loadComponent: () =>
              import('./pages/account/delete-form/delete-form').then((m) => m.DeleteForm),
          },
        ],
      },
    ],
  },
  {
    path: '',
    component: AuthLayout,
    children: [
      {
        path: 'login',
        title: 'Sign in | Movanta',
        canActivate: [guestGuard],
        loadComponent: () => import('./pages/auth/login/login').then((m) => m.Login),
      },
      {
        path: 'register',
        title: 'Create your account | Movanta',
        canActivate: [guestGuard],
        loadComponent: () => import('./pages/auth/register/register').then((m) => m.Register),
      },
      {
        path: 'forgot-password',
        title: 'Forgot password | Movanta',
        loadComponent: () =>
          import('./pages/auth/forgot-password/forgot-password').then((m) => m.ForgotPassword),
      },
      {
        path: 'reset-password',
        title: 'Choose a new password | Movanta',
        loadComponent: () =>
          import('./pages/auth/reset-password/reset-password').then((m) => m.ResetPassword),
      },
      {
        path: 'verify-email',
        title: 'Verify your email | Movanta',
        loadComponent: () =>
          import('./pages/auth/verify-email/verify-email').then((m) => m.VerifyEmail),
      },
      {
        path: 'confirm-email',
        title: 'Confirm your new email | Movanta',
        loadComponent: () =>
          import('./pages/auth/confirm-email/confirm-email').then((m) => m.ConfirmEmail),
      },
      {
        path: 'undo-email-change',
        title: 'Undo email change | Movanta',
        loadComponent: () =>
          import('./pages/auth/undo-email-change/undo-email-change').then((m) => m.UndoEmailChange),
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
