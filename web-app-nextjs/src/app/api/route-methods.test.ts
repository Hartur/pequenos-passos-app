import { describe, expect, it, vi } from "vitest";

vi.mock("next/server", () => ({ connection: async () => {}, after: () => {} }));

const HTTP_METHODS = ["GET", "POST", "PUT", "PATCH", "DELETE"] as const;

const routeModules = import.meta.glob<Record<string, unknown>>("./**/route.ts", { eager: true });

/**
 * A method a route file does not export is answered by Next.js itself, with a
 * bare 405 that skips `apiRoute` (no Problem Details, `X-Request-Id` or cache
 * headers). Every API route must therefore export all methods, the unsupported
 * ones through `methodNotAllowed()` (or `cronRoute()`), so they answer
 * Problem Details `HTTP_405` like Spring.
 */
describe("API route files", () => {
  const files = Object.keys(routeModules).sort();

  it("are found", () => {
    expect(files).toContain("./v1/habits/route.ts");
    expect(files).toContain("./cron/maintenance/route.ts");
  });

  it.each(files)("%s exports a handler for every method", (file) => {
    const routeModule = routeModules[file];
    for (const method of HTTP_METHODS) {
      expect(typeof routeModule[method], `${file} ${method}`).toBe("function");
    }
  });
});
