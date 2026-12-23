/**
 * Regras dos campos das telas de acesso, iguais às dos formulários do Angular. Servem só para explicar
 * o erro antes do envio; quem decide é a API.
 */

// Mesmo padrão do `Validators.email` do Angular.
const EMAIL_PATTERN =
  /^(?=.{1,254}$)(?=.{1,64}@)[a-zA-Z0-9!#$%&'*+/=?^_`{|}~-]+(?:\.[a-zA-Z0-9!#$%&'*+/=?^_`{|}~-]+)*@[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(?:\.[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)*$/;

export const EMAIL_MAX_LENGTH = 254;
export const DISPLAY_NAME_MAX_LENGTH = 80;
export const PASSWORD_MIN_LENGTH = 12;
export const PASSWORD_MAX_LENGTH = 72;
/** Limite da API (e do BCrypt) medido em bytes UTF-8: letras acentuadas e emojis ocupam mais de um. */
export const PASSWORD_MAX_BYTES = 72;

/** E-mail obrigatório, no formato aceito e com até 254 caracteres. */
export function isValidEmail(value: string): boolean {
  return value.length > 0 && value.length <= EMAIL_MAX_LENGTH && EMAIL_PATTERN.test(value);
}

/** Código de 5 números enviado por e-mail; zeros à esquerda fazem parte dele. */
export function isValidAccessCode(value: string): boolean {
  return /^\d{5}$/.test(value);
}

/** Nova senha com pelo menos 12 caracteres e no máximo 72 bytes UTF-8, como exige a API. */
export function isValidNewPassword(value: string): boolean {
  return value.length >= PASSWORD_MIN_LENGTH && new TextEncoder().encode(value).byteLength <= PASSWORD_MAX_BYTES;
}

export function isValidDisplayName(value: string): boolean {
  return value.length > 0 && value.length <= DISPLAY_NAME_MAX_LENGTH;
}
