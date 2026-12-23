import { describe, expect, it } from "vitest";
import { formatLongDate, formatShortDate } from "./pt-br-dates";

describe("pt-BR dates", () => {
  it("formats instants with the long month", () => {
    expect(formatLongDate("2027-03-10T12:00:00Z")).toBe("10 de março de 2027");
  });

  it("keeps a date without time on the same day", () => {
    expect(formatLongDate("2027-03-01")).toBe("1 de março de 2027");
    expect(formatShortDate("2027-03-01")).toBe("1 mar. 2027");
  });

  it("returns an empty text for missing or invalid values", () => {
    expect(formatLongDate(undefined)).toBe("");
    expect(formatShortDate("amanhã")).toBe("");
  });
});
