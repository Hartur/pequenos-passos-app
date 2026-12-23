/**
 * Current version of the Termos de Uso e Política de Privacidade that a new
 * account must accept. Must match Spring's `TermsOfUse.CURRENT_VERSION`, the
 * web `TERMS_VERSION` and the Android `TermsOfUse.VERSION`.
 */
export const CURRENT_TERMS_VERSION = "2026-12-21";

export function isCurrentTermsVersion(version: string | null | undefined): boolean {
  return version === CURRENT_TERMS_VERSION;
}
