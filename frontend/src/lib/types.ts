// Payloads of the Kenvia REST API (money is always integer cents).

export type Role = "PLATFORM_ADMIN" | "TENANT_OWNER" | "TENANT_ATTENDANT";

export interface User {
  id: string;
  tenantId: string | null;
  email: string;
  name: string;
  role: Role;
  active: boolean;
}

export interface LoginResponse {
  accessToken: string;
  tokenType: string;
  expiresAt: string;
  user: User;
}

export type BotStatus = "ACTIVE" | "PAUSED";
export type SenderType = "CUSTOMER" | "BOT" | "HUMAN";

export interface Conversation {
  id: string;
  customerPhone: string;
  customerName: string | null;
  botStatus: BotStatus;
  assignedUserId: string | null;
  assignedUserName: string | null;
  botStatusChangedAt: string | null;
  admin: boolean;
  lastMessageAt: string;
  lastMessage: { senderType: SenderType; content: string; at: string } | null;
}

export interface ChatMessage {
  id: string;
  direction: "INBOUND" | "OUTBOUND";
  senderType: SenderType;
  content: string;
  status: "RECEIVED" | "PENDING" | "SENT" | "FAILED";
  authorName: string | null;
  createdAt: string;
  sentAt: string | null;
}

export type OrderStatus = "CREATED" | "CONFIRMED" | "PREPARING" | "OUT_FOR_DELIVERY" | "DELIVERED" | "CANCELLED";
export type PaymentStatus = "PENDING" | "PAID" | "PAY_ON_DELIVERY" | "REFUNDED" | "FAILED";
export type PaymentMethod = "PIX" | "CARD_LINK" | "PAY_ON_DELIVERY";

export interface OrderLine {
  name: string;
  option: string;
  quantity: number;
  unitPriceCents: number;
  totalCents: number;
  notes: string | null;
}

export interface Order {
  id: string;
  number: number;
  customerName: string | null;
  customerPhone: string;
  items: OrderLine[];
  street: string;
  neighborhood: string;
  reference: string | null;
  deliveryFeeStatus: "KNOWN" | "TO_CONFIRM";
  subtotalCents: number;
  deliveryFeeCents: number | null;
  totalCents: number;
  paymentMethod: PaymentMethod;
  cash: boolean;
  changeForCents: number | null;
  status: OrderStatus;
  paymentStatus: PaymentStatus;
  createdAt: string;
}

export interface OrderHistoryEvent {
  kind: "STATUS" | "PAYMENT";
  from: string | null;
  to: string;
  actor: string;
  at: string;
}

export interface OrderDetail {
  order: Order;
  history: OrderHistoryEvent[];
}

export type DayOfWeek = "MONDAY" | "TUESDAY" | "WEDNESDAY" | "THURSDAY" | "FRIDAY" | "SATURDAY" | "SUNDAY";

export interface OpeningHours {
  day: DayOfWeek;
  opensAt: string;
  closesAt: string;
}

export interface Profile {
  displayName: string | null;
  phone: string | null;
  address: string | null;
  timezone: string;
  paymentMethods: PaymentMethod[];
  openingHours: OpeningHours[];
  updatedAt: string | null;
}

export interface DeliveryFee {
  neighborhood: string;
  feeCents: number;
}

export interface AdminPhone {
  phone: string;
  name: string | null;
}

export interface MenuOption {
  label: string;
  priceCents: number;
}

export interface MenuItem {
  id?: string | null;
  name: string;
  description: string | null;
  options: MenuOption[];
}

export interface Menu {
  id: string;
  date: string;
  items: MenuItem[];
  notes: string | null;
  source: "PANEL" | "WHATSAPP";
  updatedAt: string;
}

export interface Tenant {
  id: string;
  slug: string;
  name: string;
  verticalId: string;
  status: string;
  createdAt: string;
}

export interface ChannelConnection {
  instanceName: string;
  status: "PENDING" | "CONNECTED" | "DISCONNECTED";
  qrCodeBase64: string | null;
  pairingCode: string | null;
}

/** Pushed on /topic/tenants/{tenantId}: the panel reloads what the event touches. */
export interface PanelEvent {
  type: "MESSAGE" | "CONVERSATION" | "DOMAIN_EVENT";
  conversationId: string | null;
  messageId: string | null;
  name: string | null;
}
