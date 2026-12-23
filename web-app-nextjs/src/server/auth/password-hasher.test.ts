import { describe, expect, it } from "vitest";
import { hashPassword, verifyPassword } from "./password-hasher";

describe("password hasher", () => {
  it("refuses to hash passwords over 72 UTF-8 bytes, like Spring's BCrypt.hashpw", async () => {
    // 37 two-byte characters: within 72 UTF-16 units, but 74 bytes.
    await expect(hashPassword("é".repeat(37))).rejects.toThrow(RangeError);
  });

  it("compares only the first 72 bytes of a longer candidate, like Spring's BCrypt.checkpw", async () => {
    const stored = "é".repeat(36); // exactly 72 bytes
    const hash = await hashPassword(stored);
    expect(await verifyPassword(stored, hash)).toBe(true);
    expect(await verifyPassword(`${stored}x`, hash)).toBe(true);
    expect(await verifyPassword(`${"é".repeat(35)}ab`, hash)).toBe(false);
  });
});
