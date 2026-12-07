import type { DayOfWeek, OrderStatus, PaymentMethod, PaymentStatus } from "./types";

const money = new Intl.NumberFormat("pt-BR", { style: "currency", currency: "BRL" });

/** 4900 -> "R$ 49,00" (the API always speaks in cents). */
export function formatMoney(cents: number | null | undefined): string {
  return cents == null ? "—" : money.format(cents / 100).replace(/ /g, " ");
}

/** "18", "18,5", "R$ 18,50" -> 1850; null when it is not a valid amount. */
export function parseMoney(text: string): number | null {
  const cleaned = text.replace(/R\$|\s/g, "").replace(/\./g, "").replace(",", ".");
  if (!/^\d+(\.\d{1,2})?$/.test(cleaned)) return null;
  return Math.round(Number(cleaned) * 100);
}

export function formatTime(iso: string): string {
  return new Date(iso).toLocaleTimeString("pt-BR", { hour: "2-digit", minute: "2-digit" });
}

export function formatDateTime(iso: string): string {
  return new Date(iso).toLocaleString("pt-BR", { day: "2-digit", month: "2-digit", hour: "2-digit", minute: "2-digit" });
}

/** "5521988887777" -> "+55 (21) 98888-7777"; anything else is returned as is. */
export function formatPhone(phone: string): string {
  const m = /^55(\d{2})(\d{4,5})(\d{4})$/.exec(phone);
  return m ? `+55 (${m[1]}) ${m[2]}-${m[3]}` : phone;
}

/** Today in the browser's timezone, as the API expects (yyyy-MM-dd). */
export function isoDate(date: Date = new Date()): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, "0");
  const d = String(date.getDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

export const ORDER_STATUS_LABEL: Record<OrderStatus, string> = {
  CREATED: "Criado",
  CONFIRMED: "Novo",
  PREPARING: "Em preparo",
  OUT_FOR_DELIVERY: "Saiu para entrega",
  DELIVERED: "Entregue",
  CANCELLED: "Cancelado",
};

export const PAYMENT_STATUS_LABEL: Record<PaymentStatus, string> = {
  PENDING: "Aguardando pagamento",
  PAID: "Pago",
  PAY_ON_DELIVERY: "Paga na entrega",
  REFUNDED: "Estornado",
  FAILED: "Pagamento falhou",
};

export const PAYMENT_METHOD_LABEL: Record<PaymentMethod, string> = {
  PIX: "Pix",
  CARD_LINK: "Link de cartão",
  PAY_ON_DELIVERY: "Na entrega",
};

export const DAYS: { day: DayOfWeek; label: string }[] = [
  { day: "MONDAY", label: "Segunda" },
  { day: "TUESDAY", label: "Terça" },
  { day: "WEDNESDAY", label: "Quarta" },
  { day: "THURSDAY", label: "Quinta" },
  { day: "FRIDAY", label: "Sexta" },
  { day: "SATURDAY", label: "Sábado" },
  { day: "SUNDAY", label: "Domingo" },
];
