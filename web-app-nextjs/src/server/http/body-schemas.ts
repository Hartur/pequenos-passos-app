import { domainToASCII } from "node:url";
import { z } from "zod";
import { isJavaBlank } from "@/domain/account/text";

/**
 * Zod building blocks that bind JSON like Jackson and validate like Bean
 * Validation, so request bodies fail with the same code as in Spring:
 * `HTTP_400` when the JSON cannot be bound and `VALIDATION_FAILED` when a rule
 * (size, format, blank) is broken. See `readJsonBody`.
 */

/**
 * A Java `String` field: Jackson also binds JSON numbers and booleans as their
 * text, so `123` is a rule failure (not a type failure), as in Spring.
 */
export function jsonText() {
  return z.preprocess(
    (value) => (typeof value === "number" || typeof value === "boolean" ? String(value) : value),
    z.string(),
  );
}

/** `@NotBlank`: present, not null and not only Java whitespace. */
export function notBlankText() {
  return jsonText().refine((value) => !isJavaBlank(value));
}

const LOCAL_ATOM = "[a-z0-9!#$%&'*+/=?^_`{|}~\\u0080-\\uFFFF-]+";
const LOCAL_PART = new RegExp(`^${LOCAL_ATOM}(?:\\.${LOCAL_ATOM})*$`, "iu");
const DOMAIN_LABEL = /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/i;
const IP_LITERAL = /^\[(?:\d{1,3}(?:\.\d{1,3}){3}|IPv6:[0-9a-f:.]+)\]$/i;

/**
 * Hibernate Validator `@Email`, which is looser than RFC-strict validators:
 * a single-label domain such as `localhost` is accepted. Empty text is valid
 * (`@NotBlank` rejects it). Quoted local parts are not supported.
 */
export function isEmailAddress(value: string): boolean {
  if (value === "") {
    return true;
  }
  const at = value.lastIndexOf("@");
  if (at <= 0 || at === value.length - 1) {
    return false;
  }
  const local = value.slice(0, at);
  const domain = value.slice(at + 1);
  if (local.length > 64 || !LOCAL_PART.test(local)) {
    return false;
  }
  if (IP_LITERAL.test(domain)) {
    return true;
  }
  if (domain.endsWith(".")) {
    return false;
  }
  const ascii = domainToASCII(domain);
  return ascii !== "" && ascii.length <= 255 && ascii.split(".").every((label) => DOMAIN_LABEL.test(label));
}

/** `@Email @NotBlank @Size(max = 254)`, the e-mail field of every authentication body. */
export function emailField() {
  return notBlankText()
    .refine(isEmailAddress)
    .refine((value) => value.length <= 254);
}
