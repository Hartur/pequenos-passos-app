import { describe, expect, it } from "vitest";
import { categoryKind } from "./category-kind";

describe("categoryKind", () => {
  it("recognizes the designed categories regardless of accents and case", () => {
    expect(categoryKind(" Leitura ")).toBe("reading");
    expect(categoryKind("Exercício")).toBe("exercise");
    expect(categoryKind("ESTUDO")).toBe("study");
  });

  it("uses the generic icon for other or missing categories", () => {
    expect(categoryKind("Meditação")).toBe("other");
    expect(categoryKind(undefined)).toBe("other");
  });
});
