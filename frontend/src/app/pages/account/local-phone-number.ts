export function localPhoneNumber(phoneNumber: string | null): string {
  return (phoneNumber ?? '').replace(/^\+254(\d{3})(\d{3})(\d{3})$/, '0$1 $2 $3');
}
