/** Password rule of the Spring API: at least 12 characters and at most 72 UTF-8 bytes (the BCrypt input limit). */
export const MIN_PASSWORD_LENGTH = 12;
export const MAX_PASSWORD_BYTES = 72;

export function isAcceptablePassword(password: string | null | undefined): password is string {
  return (
    password != null &&
    password.length >= MIN_PASSWORD_LENGTH &&
    new TextEncoder().encode(password).byteLength <= MAX_PASSWORD_BYTES
  );
}
