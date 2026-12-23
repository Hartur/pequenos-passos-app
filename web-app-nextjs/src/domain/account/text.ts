/**
 * Text rules with Java semantics, so the same input is accepted or rejected
 * as in the Spring API. JavaScript's `trim()` also removes characters such as
 * the no-break space, which Java keeps.
 */

/** Java `String.trim()`: removes leading and trailing code units up to U+0020. */
export function javaTrim(value: string): string {
  let start = 0;
  let end = value.length;
  while (start < end && value.charCodeAt(start) <= 0x20) {
    start++;
  }
  while (end > start && value.charCodeAt(end - 1) <= 0x20) {
    end--;
  }
  return value.slice(start, end);
}

/**
 * Characters for which Java `Character.isWhitespace` is true: space separators
 * other than the no-break ones, line and paragraph separators, and the ASCII
 * control whitespace.
 */
const JAVA_WHITESPACE = /^[\t\n\u000B\f\r\u001C-\u001F \u1680\u2000-\u2006\u2008-\u200A\u2028\u2029\u205F\u3000]*$/;

/** Java `String.isBlank()`: empty or only Java whitespace. */
export function isJavaBlank(value: string): boolean {
  return JAVA_WHITESPACE.test(value);
}
