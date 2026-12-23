// @vitest-environment jsdom
import { cleanup, render } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import type { Bucket } from "./records-data";
import { RecordsChart } from "./RecordsChart";

afterEach(() => cleanup());

const bucket = (key: string, counts: Partial<Bucket["counts"]>, future = false): Bucket => {
  const all = { done: 0, partial: 0, "not-done": 0, none: 0, ...counts };
  return { key, label: key, name: key, future, counts: all, total: all.done + all.partial + all["not-done"] + all.none };
};

describe("RecordsChart", () => {
  it("draws one segment per state, keeps future blank and lists the rest in a table", () => {
    const { container } = render(
      <RecordsChart buckets={[bucket("a", { done: 1, partial: 1, none: 2 }), bucket("b", {}), bucket("c", {}, true)]} summary="Resumo" unit="Dia" />,
    );
    expect(container.querySelectorAll('[data-bucket="a"] [data-segment]')).toHaveLength(3);
    const partial = container.querySelector('[data-bucket="a"] [data-segment="partial"]')!.getAttribute("fill")!;
    expect(partial).toMatch(/^url\(#records-chart-[A-Za-z0-9_-]+-partial\)$/);
    expect(container.querySelector(partial.slice(4, -1))).not.toBeNull();
    expect(container.querySelector('[data-bucket="b"] [data-nothing]')).not.toBeNull();
    expect(container.querySelectorAll('[data-bucket="c"] [data-segment], [data-bucket="c"] [data-nothing]')).toHaveLength(0);
    expect(container.querySelectorAll("tbody tr")).toHaveLength(2);
  });
});
