import { HttpErrorResponse } from '@angular/common/http';

export interface ProblemDetail {
  detail?: string;
  errors?: Record<string, string>;
  retryAfterSeconds?: number;
}

export function problemOf(error: unknown): ProblemDetail {
  if (error instanceof HttpErrorResponse && error.error && typeof error.error === 'object') {
    return error.error as ProblemDetail;
  }
  return {};
}

export function statusOf(error: unknown): number | null {
  return error instanceof HttpErrorResponse ? error.status : null;
}

export function genericErrorMessage(error: unknown): string {
  switch (statusOf(error)) {
    case 0:
    case 502:
    case 503:
    case 504:
      return "Can't reach Movanta right now. Check your connection and try again.";
    case 400:
      return "Some of these details weren't accepted. Check them and try again.";
    default:
      return 'Something went wrong on our side. Try again in a moment.';
  }
}
