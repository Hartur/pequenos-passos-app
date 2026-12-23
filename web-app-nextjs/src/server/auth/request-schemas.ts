import { z } from "zod";
import { emailField, jsonText, notBlankText } from "@/server/http/body-schemas";

/**
 * Request bodies of the authentication and account endpoints, with the Bean
 * Validation rules of Spring's request records. Unknown properties are
 * ignored, as Jackson does.
 */

const clientType = z.enum(["WEB", "ANDROID"]).nullish();
const VERIFICATION_CODE = /^\d{5}$/;

/** `@NotBlank @Size(min = 12, max = 72)`. */
const newPassword = () => notBlankText().refine((value) => value.length >= 12 && value.length <= 72);
const maxLength = (max: number) => jsonText().refine((value) => value.length <= max);
const code = () => notBlankText().refine((value) => VERIFICATION_CODE.test(value));

export const registerRequest = z.object({
  email: emailField(),
  password: newPassword(),
  displayName: maxLength(80).nullish(),
  timezone: maxLength(64).nullish(),
  clientType,
  acceptedTermsVersion: jsonText().nullish(),
});

export const loginRequest = z.object({
  email: emailField(),
  password: notBlankText().refine((value) => value.length <= 72),
  clientType,
});

export const refreshRequest = z.object({
  refreshToken: maxLength(128).nullish(),
});

export const emailRequest = z.object({ email: emailField() });

export const emailConfirmationRequest = z.object({ email: emailField(), code: code() });

export const passwordResetConfirmation = z.object({ email: emailField(), code: code(), newPassword: newPassword() });

export const updateAccountRequest = z.object({
  displayName: maxLength(80).nullish(),
  timezone: maxLength(64).nullish(),
});

export const changePasswordRequest = z.object({
  currentPassword: notBlankText(),
  newPassword: newPassword(),
});

export const deleteAccountRequest = z.object({
  password: notBlankText().refine((value) => value.length <= 72),
});
