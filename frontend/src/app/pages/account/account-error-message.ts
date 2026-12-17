import { genericErrorMessage, statusOf } from '../../core/http/problem-detail';

export function accountErrorMessage(error: unknown): string {
  return statusOf(error) === 403
    ? "This account is suspended, so you can't make changes."
    : genericErrorMessage(error);
}
