import "server-only";
import { AccountProfileViolation, INVALID_DISPLAY_NAME } from "@/domain/account/account-profile-policy";
import { ApiError } from "@/server/http/api-error";

/** API errors shared by the authentication and account services, with Spring's codes and texts. */

export function invalidCredentials(): ApiError {
  return new ApiError(401, "INVALID_CREDENTIALS", "As credenciais informadas são inválidas.");
}

export function invalidPassword(): ApiError {
  return new ApiError(400, "INVALID_PASSWORD", "A senha deve ter pelo menos 12 caracteres e no máximo 72 bytes UTF-8.");
}

/** Maps profile rule violations to the errors shared by registration and profile updates. */
export function profileError(violation: AccountProfileViolation): ApiError {
  const message =
    violation.code === INVALID_DISPLAY_NAME ? "O nome de exibição não pode ficar vazio." : "O fuso horário informado é inválido.";
  return new ApiError(400, violation.code, message);
}

/** Runs a profile rule and converts its violation into the API error. */
export function withProfileErrors<T>(rule: () => T): T {
  try {
    return rule();
  } catch (error) {
    if (error instanceof AccountProfileViolation) {
      throw profileError(error);
    }
    throw error;
  }
}
