import { describe, expect, it } from "vitest";
import { isAcceptablePassword } from "./password-policy";
import { isJavaBlank, javaTrim } from "./text";

describe("Java text semantics", () => {
  it("trims only code units up to U+0020", () => {
    expect(javaTrim("\t Ana \n")).toBe("Ana");
    expect(javaTrim("\u00A0Ana\u00A0")).toBe("\u00A0Ana\u00A0");
    expect(javaTrim("   ")).toBe("");
  });

  it("treats Java whitespace as blank but not the no-break space", () => {
    expect(isJavaBlank("")).toBe(true);
    expect(isJavaBlank(" \t\u2003")).toBe(true);
    expect(isJavaBlank("\u00A0")).toBe(false);
    expect(isJavaBlank(" a ")).toBe(false);
  });
});

describe("password policy", () => {
  it("needs 12 characters and at most 72 UTF-8 bytes", () => {
    expect(isAcceptablePassword("a".repeat(11))).toBe(false);
    expect(isAcceptablePassword("a".repeat(12))).toBe(true);
    expect(isAcceptablePassword("a".repeat(72))).toBe(true);
    expect(isAcceptablePassword("é".repeat(36))).toBe(true);
    expect(isAcceptablePassword("é".repeat(37))).toBe(false);
    expect(isAcceptablePassword(null)).toBe(false);
  });
});
