import { describe, expect, it } from "vitest";
import { NAV_ITEMS, isNavItemActive } from "./navigation";

describe("navigation", () => {
  it("has the four destinations in order", () => {
    expect(NAV_ITEMS.map((item) => item.label)).toEqual(["Hoje", "Hábitos", "Registros", "Mais"]);
    expect(NAV_ITEMS.map((item) => item.path)).toEqual(["/hoje", "/habitos", "/registros", "/mais"]);
  });

  it("marks the destination of the current route and of its children", () => {
    expect(isNavItemActive("/habitos", "/habitos")).toBe(true);
    expect(isNavItemActive("/habitos/123", "/habitos")).toBe(true);
    expect(isNavItemActive("/habitosx", "/habitos")).toBe(false);
    expect(isNavItemActive("/assinatura", "/mais")).toBe(false);
    expect(isNavItemActive(null, "/hoje")).toBe(false);
  });
});
