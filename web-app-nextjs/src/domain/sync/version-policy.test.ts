import { describe, expect, it } from "vitest";
import { isStale } from "./version-policy";

describe("VersionPolicy", () => {
  it("absent expected version is never stale", () => {
    expect(isStale(null, 7)).toBe(false);
    expect(isStale(undefined, 7)).toBe(false);
  });

  it("matching version is not stale", () => {
    expect(isStale(3, 3)).toBe(false);
    expect(isStale(0, 0)).toBe(false);
  });

  it("different version is stale in both directions", () => {
    expect(isStale(2, 3)).toBe(true);
    expect(isStale(4, 3)).toBe(true);
  });
});
