import { useCallback, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import type { Order, OrderDetail, OrderStatus, PanelEvent, PaymentStatus } from "@/lib/types";
import {
  formatDateTime,
  formatMoney,
  formatPhone,
  formatTime,
  isoDate,
  ORDER_STATUS_LABEL,
  PAYMENT_METHOD_LABEL,
  PAYMENT_STATUS_LABEL,
} from "@/lib/format";
import { BOARD_COLUMNS, canCancel, canMarkPaid, groupByStatus, nextStatus } from "@/lib/orders";
import { usePanelEvents } from "@/lib/realtime";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Feedback } from "@/components/ui/feedback";
import { cn } from "@/lib/utils";

const NEXT_LABEL: Partial<Record<OrderStatus, string>> = {
  PREPARING: "Preparar",
  OUT_FOR_DELIVERY: "Saiu para entrega",
  DELIVERED: "Entregue",
};

export function OrdersPage() {
  const [date, setDate] = useState(isoDate());
  const [openId, setOpenId] = useState<string | null>(null);
  const [fresh, setFresh] = useState(false);
  const orders = useQuery({
    queryKey: ["orders", date],
    queryFn: () => api<Order[]>(`/api/orders?date=${date}`),
  });

  usePanelEvents(
    useCallback((event: PanelEvent) => {
      if (event.name === "OrderPlaced") {
        setFresh(true);
        window.setTimeout(() => setFresh(false), 8_000);
      }
    }, []),
  );

  const board = groupByStatus(orders.data ?? []);
  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-wrap items-center gap-3">
        <h1 className="text-xl font-semibold">Pedidos</h1>
        <Input type="date" value={date} onChange={(e) => setDate(e.target.value || isoDate())} className="w-40" />
        {fresh && <Badge className="animate-pulse">Novo pedido chegou!</Badge>}
        <Feedback error={orders.error} />
      </div>
      <div className="grid gap-3 overflow-x-auto md:grid-cols-5">
        {BOARD_COLUMNS.map((status) => (
          <section key={status} className="flex min-w-56 flex-col gap-2 rounded-lg bg-muted/60 p-2">
            <h2 className="px-1 text-sm font-semibold">
              {ORDER_STATUS_LABEL[status]} <span className="text-muted-foreground">({board[status].length})</span>
            </h2>
            {board[status].map((order) => (
              <OrderCard key={order.id} order={order} onOpen={() => setOpenId(order.id)} />
            ))}
          </section>
        ))}
      </div>
      {openId && <OrderDrawer id={openId} onClose={() => setOpenId(null)} />}
    </div>
  );
}

function paymentVariant(status: PaymentStatus) {
  return status === "PAID" ? "default" : status === "FAILED" ? "destructive" : status === "PENDING" ? "warning" : "muted";
}

function useOrderActions(order: Order) {
  const queryClient = useQueryClient();
  const done = () => {
    void queryClient.invalidateQueries({ queryKey: ["orders"] });
    void queryClient.invalidateQueries({ queryKey: ["order", order.id] });
  };
  const move = useMutation({
    mutationFn: (status: OrderStatus) => api(`/api/orders/${order.id}/status`, { method: "PATCH", body: { status } }),
    onSuccess: done,
    onError: done,
  });
  const pay = useMutation({
    mutationFn: (paymentStatus: PaymentStatus) =>
      api(`/api/orders/${order.id}/payment-status`, { method: "PATCH", body: { paymentStatus } }),
    onSuccess: done,
    onError: done,
  });
  return { move, pay };
}

function OrderCard({ order, onOpen }: { order: Order; onOpen: () => void }) {
  const { move } = useOrderActions(order);
  const next = nextStatus(order.status);
  return (
    <Card className="flex flex-col gap-2 p-3 text-sm">
      <button type="button" onClick={onOpen} className="flex flex-col gap-1 text-left">
        <span className="flex items-center gap-2">
          <span className="font-semibold">nº {order.number}</span>
          <span className="text-xs text-muted-foreground">{formatTime(order.createdAt)}</span>
          <span className="ml-auto font-medium">{formatMoney(order.totalCents)}</span>
        </span>
        <span className="truncate">{order.customerName ?? formatPhone(order.customerPhone)}</span>
        <span className="text-xs text-muted-foreground">
          {order.items.map((i) => `${i.quantity}x ${i.name} (${i.option})`).join(", ")}
        </span>
        <span className="flex flex-wrap gap-1">
          <Badge variant={paymentVariant(order.paymentStatus)}>{PAYMENT_STATUS_LABEL[order.paymentStatus]}</Badge>
          <Badge variant="muted">{PAYMENT_METHOD_LABEL[order.paymentMethod]}</Badge>
          {order.deliveryFeeStatus === "TO_CONFIRM" && <Badge variant="warning">Taxa a confirmar</Badge>}
        </span>
      </button>
      {next && next !== "CONFIRMED" && (
        <Button size="sm" onClick={() => move.mutate(next)} disabled={move.isPending}>
          {NEXT_LABEL[next]}
        </Button>
      )}
      <Feedback error={move.error} />
    </Card>
  );
}

function OrderDrawer({ id, onClose }: { id: string; onClose: () => void }) {
  const detail = useQuery({
    queryKey: ["order", id],
    queryFn: () => api<OrderDetail>(`/api/orders/${id}`),
  });
  return (
    <div className="fixed inset-0 z-10 flex justify-end bg-black/30" onClick={onClose}>
      <aside
        className="h-full w-full max-w-md overflow-y-auto bg-background p-4 shadow-xl"
        onClick={(e) => e.stopPropagation()}
        aria-label="Detalhes do pedido"
      >
        <div className="mb-3 flex items-center">
          <h2 className="text-lg font-semibold">Pedido {detail.data ? `nº ${detail.data.order.number}` : ""}</h2>
          <Button variant="ghost" size="sm" className="ml-auto" onClick={onClose}>Fechar</Button>
        </div>
        <Feedback error={detail.error} />
        {detail.data && <OrderDetailView detail={detail.data} />}
      </aside>
    </div>
  );
}

function OrderDetailView({ detail }: { detail: OrderDetail }) {
  const { order, history } = detail;
  const { move, pay } = useOrderActions(order);
  return (
    <div className="flex flex-col gap-4 text-sm">
      <div className="flex flex-wrap gap-1">
        <Badge>{ORDER_STATUS_LABEL[order.status]}</Badge>
        <Badge variant={paymentVariant(order.paymentStatus)}>{PAYMENT_STATUS_LABEL[order.paymentStatus]}</Badge>
      </div>
      <div>
        <p className="font-medium">{order.customerName ?? "Cliente"}</p>
        <p className="text-muted-foreground">{formatPhone(order.customerPhone)}</p>
        <p>{order.street} — {order.neighborhood}</p>
        {order.reference && <p className="text-muted-foreground">Referência: {order.reference}</p>}
      </div>
      <table className="w-full">
        <tbody>
          {order.items.map((item, i) => (
            <tr key={i} className="border-b border-border">
              <td className="py-1">{item.quantity}x {item.name} ({item.option}){item.notes ? ` — ${item.notes}` : ""}</td>
              <td className="py-1 text-right">{formatMoney(item.totalCents)}</td>
            </tr>
          ))}
          <tr><td className="pt-2">Subtotal</td><td className="pt-2 text-right">{formatMoney(order.subtotalCents)}</td></tr>
          <tr>
            <td>Entrega</td>
            <td className="text-right">
              {order.deliveryFeeStatus === "TO_CONFIRM" ? "a confirmar" : formatMoney(order.deliveryFeeCents)}
            </td>
          </tr>
          <tr className="font-semibold"><td>Total</td><td className="text-right">{formatMoney(order.totalCents)}</td></tr>
        </tbody>
      </table>
      <p>
        Pagamento: {PAYMENT_METHOD_LABEL[order.paymentMethod]}
        {order.cash && (order.changeForCents ? ` · dinheiro, troco para ${formatMoney(order.changeForCents)}` : " · dinheiro")}
      </p>
      <div className="flex flex-wrap gap-2">
        {canMarkPaid(order.paymentStatus) && (
          <Button size="sm" variant="outline" onClick={() => pay.mutate("PAID")} disabled={pay.isPending}>
            Marcar como pago
          </Button>
        )}
        {canCancel(order.status) && (
          <Button
            size="sm"
            variant="destructive"
            disabled={move.isPending}
            onClick={() => window.confirm(`Cancelar o pedido nº ${order.number}? O cliente será avisado.`) && move.mutate("CANCELLED")}
          >
            Cancelar pedido
          </Button>
        )}
      </div>
      <Feedback error={move.error ?? pay.error} />
      <div>
        <h3 className="mb-1 font-medium">Histórico</h3>
        <ul className="space-y-1 text-muted-foreground">
          {history.map((e, i) => (
            <li key={i} className={cn(e.kind === "PAYMENT" && "italic")}>
              {formatDateTime(e.at)} ·{" "}
              {e.kind === "STATUS"
                ? ORDER_STATUS_LABEL[e.to as OrderStatus]
                : `Pagamento: ${PAYMENT_STATUS_LABEL[e.to as PaymentStatus]}`}{" "}
              · {actorLabel(e.actor)}
            </li>
          ))}
        </ul>
      </div>
    </div>
  );
}

function actorLabel(actor: string): string {
  if (actor === "customer") return "cliente";
  if (actor === "payment") return "provedor de pagamento";
  return "equipe";
}
