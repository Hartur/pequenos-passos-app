import { describe, expect, it } from "vitest";
import { loginPathFor, returnPathOrDefault, safeReturnPath } from "./return-url";

describe("safeReturnPath", () => {
  it.each(["/hoje", "/habitos/123", "/registros?periodo=semana", "/mais#dados", "/assinatura"])("accepts the internal path %s", (path) => {
    expect(safeReturnPath(path)).toBe(path);
  });

  it.each([
    ["empty", ""],
    ["null", null],
    ["undefined", undefined],
    ["absolute URL", "https://evil.example/hoje"],
    ["scheme-relative URL", "//evil.example"],
    ["backslash after slash", "/\\evil.example"],
    ["backslash later", "/hoje\\..\\..\\evil"],
    ["javascript scheme", "javascript:alert(1)"],
    ["relative path", "hoje"],
    ["tab that browsers strip", "/\t/evil.example"],
    ["newline that browsers strip", "/\n/evil.example"],
    ["space", "/ /evil.example"],
    ["non-breaking space", "/ /evil.example"],
    ["null byte", "/hoje\u0000"],
    ["very long value", `/${"a".repeat(3000)}`],
  ])("rejects %s", (_label, value) => {
    expect(safeReturnPath(value as string | null | undefined)).toBeNull();
  });

  it.each(["/entrar", "/entrar?returnUrl=%2Fhoje", "/cadastro", "/confirmar-email?code=1", "/recuperar-senha", "/redefinir-senha"])(
    "rejects the access page %s, to avoid loops",
    (path) => {
      expect(safeReturnPath(path)).toBeNull();
    },
  );

  it("normalizes dot segments without leaving the site", () => {
    expect(safeReturnPath("/habitos/../mais")).toBe("/mais");
  });
});

describe("returnPathOrDefault", () => {
  it("falls back to Hoje", () => {
    expect(returnPathOrDefault(null)).toBe("/hoje");
    expect(returnPathOrDefault("//evil.example")).toBe("/hoje");
    expect(returnPathOrDefault("/registros")).toBe("/registros");
  });
});

describe("loginPathFor", () => {
  it("keeps the current page to come back after signing in", () => {
    expect(loginPathFor("/habitos/123?x=1")).toBe("/entrar?returnUrl=%2Fhabitos%2F123%3Fx%3D1");
  });

  it("drops unsafe or access paths", () => {
    expect(loginPathFor("//evil.example")).toBe("/entrar");
    expect(loginPathFor("/entrar")).toBe("/entrar");
    expect(loginPathFor(undefined)).toBe("/entrar");
  });
});
