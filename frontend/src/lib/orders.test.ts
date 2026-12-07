import { canCancel, canMarkPaid, groupByStatus, nextStatus } from "./orders";
import type { Order } from "./types";

const order = (id: string, status: Order["status"], createdAt: string): Order => ({
  id, number: 1, customerName: null, customerPhone: "5521900000001", items: [], street: "Rua A", neighborhood: "Centro",
  reference: null, deliveryFeeStatus: "KNOWN", subtotalCents: 0, deliveryFeeCents: 0, totalCents: 0,
  paymentMethod: "PIX", cash: false, changeForCents: null, status, paymentStatus: "PENDING", createdAt,
});

describe("order board", () => {
  it("follows the kitchen's lifecycle", () => {
    expect(nextStatus("CONFIRMED")).toBe("PREPARING");
    expect(nextStatus("PREPARING")).toBe("OUT_FOR_DELIVERY");
    expect(nextStatus("OUT_FOR_DELIVERY")).toBe("DELIVERED");
    expect(nextStatus("DELIVERED")).toBeNull();
    expect(canCancel("DELIVERED")).toBe(false);
    expect(canCancel("PREPARING")).toBe(true);
  });

  it("lets the staff mark unpaid orders as paid", () => {
    expect(canMarkPaid("PAY_ON_DELIVERY")).toBe(true);
    expect(canMarkPaid("PAID")).toBe(false);
  });

  it("groups by column, first come first served", () => {
    const board = groupByStatus([
      order("b", "CONFIRMED", "2026-12-07T12:05:00Z"),
      order("a", "CONFIRMED", "2026-12-07T12:00:00Z"),
      order("c", "DELIVERED", "2026-12-07T11:00:00Z"),
    ]);
    expect(board.CONFIRMED.map((o) => o.id)).toEqual(["a", "b"]);
    expect(board.DELIVERED.map((o) => o.id)).toEqual(["c"]);
    expect(board.PREPARING).toEqual([]);
  });
});
