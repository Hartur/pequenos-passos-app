import { describe, expect, it } from "vitest";
import { reloadAt } from "./full-navigation";

describe("reloadAt", () => {
  it.each(["https://evil.example/entrar", "//evil.example", "/\\evil.example", "javascript:alert(1)", "entrar"])(
    "refuses a path that is not internal: %s",
    (path) => {
      expect(() => reloadAt(path)).toThrow();
    },
  );
});
