import { toMenuRequest } from "./MenuPage";

describe("menu editor", () => {
  it("turns typed prices into cents", () => {
    const request = toMenuRequest(
      [{ name: " Frango assado ", description: "", options: [{ label: "P", price: "18" }, { label: "M", price: "22,50" }] }],
      "",
    );
    expect(request).toEqual({
      items: [{ id: null, name: "Frango assado", description: null,
        options: [{ label: "P", priceCents: 1800 }, { label: "M", priceCents: 2250 }] }],
      notes: null,
    });
  });

  it("explains what is missing", () => {
    expect(toMenuRequest([], "")).toBe("Adicione pelo menos um prato.");
    expect(toMenuRequest([{ name: "Bife", description: "", options: [{ label: "P", price: "abc" }] }], ""))
      .toBe('Preço inválido em "Bife" (P).');
  });
});
