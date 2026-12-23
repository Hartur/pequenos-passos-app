import { describe, expect, it } from "vitest";
import { isValidAccessCode, isValidDisplayName, isValidEmail, isValidNewPassword } from "./validation";

describe("access validation", () => {
  it("accepts five digits only, keeping leading zeros", () => {
    for (const invalid of ["", "1234", "123456", "12a45", " 1234", "１２３４５"]) expect(isValidAccessCode(invalid)).toBe(false);
    expect(isValidAccessCode("01234")).toBe(true);
  });

  it("validates e-mails like Angular", () => {
    expect(isValidEmail("pessoa+teste@example.com")).toBe(true);
    expect(isValidEmail("pessoa@localhost")).toBe(true);
    for (const invalid of ["", "pessoa", "pessoa@", "@example.com", "pessoa @example.com", `${"a".repeat(250)}@x.com`]) {
      expect(isValidEmail(invalid)).toBe(false);
    }
  });

  it("requires passwords between 12 and 72 characters", () => {
    expect(isValidNewPassword("a".repeat(11))).toBe(false);
    expect(isValidNewPassword("a".repeat(12))).toBe(true);
    expect(isValidNewPassword("a".repeat(72))).toBe(true);
    expect(isValidNewPassword("a".repeat(73))).toBe(false);
  });

  it("counts the 72 limit in UTF-8 bytes, as the API does", () => {
    expect(isValidNewPassword("é".repeat(36))).toBe(true);
    expect(isValidNewPassword("é".repeat(37))).toBe(false);
    expect(isValidNewPassword("senha-forte-" + "😀".repeat(16))).toBe(false);
  });

  it("requires a name with up to 80 characters", () => {
    expect(isValidDisplayName("")).toBe(false);
    expect(isValidDisplayName("Ana")).toBe(true);
    expect(isValidDisplayName("a".repeat(81))).toBe(false);
  });
});
