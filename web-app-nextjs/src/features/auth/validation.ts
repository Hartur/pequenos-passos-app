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

/** E-mail obrigatório, no formato aceito e com até 254 caracteres. */
export function isValidEmail(value: string): boolean {
  return value.length > 0 && value.length <= EMAIL_MAX_LENGTH && EMAIL_PATTERN.test(value);
}

/** Código de 5 números enviado por e-mail; zeros à esquerda fazem parte dele. */
export function isValidAccessCode(value: string): boolean {
  return /^\d{5}$/.test(value);
}

/** Nova senha com 12 a 72 caracteres. */
export function isValidNewPassword(value: string): boolean {
  return value.length >= PASSWORD_MIN_LENGTH && value.length <= PASSWORD_MAX_LENGTH;
}

export function isValidDisplayName(value: string): boolean {
  return value.length > 0 && value.length <= DISPLAY_NAME_MAX_LENGTH;
}
