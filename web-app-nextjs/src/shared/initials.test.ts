import { describe, expect, it } from "vitest";
import { initialsOf } from "./initials";

describe("initialsOf", () => {
  it("uses the first and last names", () => {
    expect(initialsOf("José Robscleiton Da Silva Oliveira Santos")).toBe("JS");
    expect(initialsOf("ana")).toBe("A");
    expect(initialsOf("  élida   maria ")).toBe("ÉM");
  });

  it("is empty without a name", () => {
    expect(initialsOf(null)).toBe("");
    expect(initialsOf("   ")).toBe("");
  });
});
