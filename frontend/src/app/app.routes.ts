import { Routes } from '@angular/router';
import { authGuard } from './core/auth/auth.guard';
import { AuthLayout } from './layout/auth-layout/auth-layout';

export const routes: Routes = [
  {
    path: '',
    component: AuthLayout,
    children: [
      {
        path: '',
        pathMatch: 'full',
        title: 'Movanta',
        canActivate: [authGuard],
        loadComponent: () => import('./pages/home/home').then((m) => m.Home),
      },
      {
        path: 'login',
        title: 'Sign in | Movanta',
        loadComponent: () => import('./pages/auth/login/login').then((m) => m.Login),
      },
      {
        path: 'register',
        title: 'Create your account | Movanta',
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
    ],
  },
  { path: '**', redirectTo: '' },
];
