import type { Order, OrderStatus, PaymentStatus } from "./types";

/** Kanban columns, in the order the kitchen works. CREATED never shows up: orders are born CONFIRMED. */
export const BOARD_COLUMNS: OrderStatus[] = ["CONFIRMED", "PREPARING", "OUT_FOR_DELIVERY", "DELIVERED", "CANCELLED"];

/** Next step of the lifecycle (mirrors OrderStatus.next() in the backend, which has the final word). */
export function nextStatus(status: OrderStatus): OrderStatus | null {
  switch (status) {
    case "CREATED":
      return "CONFIRMED";
    case "CONFIRMED":
      return "PREPARING";
    case "PREPARING":
      return "OUT_FOR_DELIVERY";
    case "OUT_FOR_DELIVERY":
      return "DELIVERED";
    default:
      return null;
  }
}

export function canCancel(status: OrderStatus): boolean {
  return status !== "DELIVERED" && status !== "CANCELLED";
}

/** Whether the staff can mark the payment as received (e.g. cash on delivery). */
export function canMarkPaid(payment: PaymentStatus): boolean {
  return payment === "PENDING" || payment === "PAY_ON_DELIVERY" || payment === "FAILED";
}

/** Orders by column, oldest first inside each column (first come, first served). */
export function groupByStatus(orders: Order[]): Record<OrderStatus, Order[]> {
  const board = Object.fromEntries(
    (["CREATED", ...BOARD_COLUMNS] as OrderStatus[]).map((s) => [s, [] as Order[]]),
  ) as Record<OrderStatus, Order[]>;
  for (const order of [...orders].sort((a, b) => a.createdAt.localeCompare(b.createdAt))) {
    board[order.status].push(order);
  }
  return board;
}
