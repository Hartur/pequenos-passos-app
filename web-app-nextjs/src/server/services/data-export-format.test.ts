import { strFromU8, unzipSync } from "fflate";
import { describe, expect, it } from "vitest";
import { csvFile, daysOfWeek, instant, localTime, quote, userText, value, zipFiles } from "./data-export-format";

describe("data export format (Spring's DataExportZipFactory)", () => {
  it("escapes user-typed text that spreadsheets would read as a formula", () => {
    expect(userText("=SOMA(A1)")).toBe("'=SOMA(A1)");
    expect(userText("+55")).toBe("'+55");
    expect(userText("-nota")).toBe("'-nota");
    expect(userText("@nome")).toBe("'@nome");
    expect(userText("\tx")).toBe("'\tx");
    expect(userText("\rx")).toBe("'\rx");
    expect(userText("Leitura")).toBe("Leitura");
    expect(userText("a=b")).toBe("a=b");
    expect(userText(null)).toBe("");
    expect(userText("")).toBe("");
  });

  it("keeps system-generated values unchanged", () => {
    expect(value("-1.500")).toBe("-1.500");
    expect(value(-3)).toBe("-3");
    expect(value(true)).toBe("true");
    expect(value(null)).toBe("");
    expect(quote("-1.500")).toBe('"-1.500"');
    expect(quote('a"b')).toBe('"a""b"');
    expect(quote(null)).toBe('""');
  });

  it("writes instants as Java's Instant.toString()", () => {
    expect(instant("2026-01-02 03:04:05+00")).toBe("2026-01-02T03:04:05Z");
    expect(instant("2026-01-02 00:04:05.12-03")).toBe("2026-01-02T03:04:05.120Z");
    expect(instant("2026-01-02 03:04:05.123456+00")).toBe("2026-01-02T03:04:05.123456Z");
    expect(instant(null)).toBe("");
  });

  it("writes times as Java's LocalTime.toString()", () => {
    expect(localTime("08:00:00")).toBe("08:00");
    expect(localTime("08:00:05")).toBe("08:00:05");
    expect(localTime("08:00:00.5")).toBe("08:00:00.500");
    expect(localTime("08:00:00.000123")).toBe("08:00:00.000123");
    expect(localTime(null)).toBe("");
  });

  it("exports days of week as day numbers starting on Monday", () => {
    expect(daysOfWeek(127)).toBe("1,2,3,4,5,6,7");
    expect(daysOfWeek(0b0010101)).toBe("1,3,5");
    expect(daysOfWeek(0b1000000)).toBe("7");
    expect(daysOfWeek(0)).toBe("");
  });

  it("writes CSV files with BOM, semicolons, quoted fields and CRLF", () => {
    const file = csvFile([
      ["id", "nome"],
      ["1", 'Diz "olá"; tchau'],
    ]);
    expect([...file.slice(0, 3)]).toEqual([0xef, 0xbb, 0xbf]);
    expect(new TextDecoder().decode(file.slice(3))).toBe('"id";"nome"\r\n"1";"Diz ""olá""; tchau"\r\n');
  });

  it("zips the files in order", () => {
    const zip = zipFiles([
      ["conta.csv", csvFile([["a"]])],
      ["habitos.csv", csvFile([["b"]])],
    ]);
    const files = unzipSync(zip);
    expect(Object.keys(files)).toEqual(["conta.csv", "habitos.csv"]);
    expect(strFromU8(files["habitos.csv"].slice(3))).toBe('"b"\r\n');
  });
});
