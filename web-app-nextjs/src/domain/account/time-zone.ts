/**
 * Time zone identifiers accepted for an account, close to Java `ZoneId.of`:
 * the identifier must exist and is case-sensitive (`utc` and
 * `america/sao_paulo` are rejected, as in Java). `Intl` decides existence,
 * because the dates of the account are computed with `Intl` too.
 *
 * Offsets are accepted only in the `+HH:MM` form that Java also returns, and
 * Java-only forms that `Intl` does not know (`Z`, `UTC+3`) are rejected.
 */
export function isValidTimeZone(timeZone: string): boolean {
  let resolved: string;
  try {
    resolved = new Intl.DateTimeFormat("en-US", { timeZone }).resolvedOptions().timeZone;
  } catch {
    return false;
  }
  if (resolved === timeZone) {
    return true;
  }
  if (timeZone.startsWith("+") || timeZone.startsWith("-")) {
    return false;
  }
  // `Intl` matches names case-insensitively and may resolve a link (an alias
  // such as `US/Eastern`) to another zone. Only the case differs: the input is
  // a miscased name, which Java rejects.
  return resolved.toLowerCase() !== timeZone.toLowerCase() && hasZoneNameShape(timeZone);
}

/** Links keep the IANA casing: every segment starts with an uppercase letter (`US/Eastern`, `Etc/GMT+3`, `EST5EDT`). */
function hasZoneNameShape(timeZone: string): boolean {
  return /^[A-Za-z][A-Za-z0-9~._+-]*(?:\/[A-Za-z0-9~._+-]+)*$/.test(timeZone)
    && timeZone.split("/").every((segment) => /^[A-Z]/.test(segment));
}
