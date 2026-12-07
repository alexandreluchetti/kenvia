import { formatMoney, formatPhone, parseMoney } from "./format";

describe("money", () => {
  it("formats cents as reais", () => {
    expect(formatMoney(4900)).toBe("R$ 49,00");
    expect(formatMoney(null)).toBe("—");
  });

  it("parses what people type", () => {
    expect(parseMoney("18")).toBe(1800);
    expect(parseMoney("18,5")).toBe(1850);
    expect(parseMoney("R$ 1.234,56")).toBe(123456);
    expect(parseMoney("dezoito")).toBeNull();
    expect(parseMoney("18,555")).toBeNull();
  });
});

describe("phones", () => {
  it("formats Brazilian numbers", () => {
    expect(formatPhone("5521988887777")).toBe("+55 (21) 98888-7777");
    expect(formatPhone("abc")).toBe("abc");
  });
});
