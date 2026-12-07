import { useEffect, useState } from "react";
import { Client } from "@stomp/stompjs";
import { useQueryClient, type QueryClient } from "@tanstack/react-query";
import type { PanelEvent } from "./types";

/** Queries to reload for each pushed event: the push only says what changed, the REST API has the data. */
export function invalidationsFor(event: PanelEvent): string[][] {
  switch (event.type) {
    case "MESSAGE":
      return event.conversationId ? [["conversations"], ["messages", event.conversationId]] : [["conversations"]];
    case "CONVERSATION":
      return [["conversations"]];
    case "DOMAIN_EVENT":
      return event.name && /^(Order|Payment)/.test(event.name) ? [["orders"], ["order"]] : [];
  }
}

function apply(queryClient: QueryClient, event: PanelEvent) {
  for (const queryKey of invalidationsFor(event)) {
    void queryClient.invalidateQueries({ queryKey });
  }
}

type Listener = (event: PanelEvent) => void;
const listeners = new Set<Listener>();

/** Lets a page react to pushes beyond reloading data (e.g. highlight a new order). */
export function usePanelEvents(listener: Listener) {
  useEffect(() => {
    listeners.add(listener);
    return () => {
      listeners.delete(listener);
    };
  }, [listener]);
}

/**
 * Keeps one STOMP connection per logged-in tenant user and turns pushes into query invalidations.
 * Reconnects by itself; on reconnect everything is reloaded, since pushes may have been missed meanwhile.
 */
export function useRealtime(tenantId: string | null | undefined, token: string | null): boolean {
  const queryClient = useQueryClient();
  const [connected, setConnected] = useState(false);

  useEffect(() => {
    if (!tenantId || !token) return;
    const scheme = window.location.protocol === "https:" ? "wss" : "ws";
    const client = new Client({
      brokerURL: `${scheme}://${window.location.host}/ws`,
      connectHeaders: { Authorization: `Bearer ${token}` },
      reconnectDelay: 5_000,
      heartbeatIncoming: 20_000,
      heartbeatOutgoing: 20_000,
      onConnect: () => {
        setConnected(true);
        void queryClient.invalidateQueries();
        client.subscribe(`/topic/tenants/${tenantId}`, (frame) => {
          const event = JSON.parse(frame.body) as PanelEvent;
          apply(queryClient, event);
          listeners.forEach((listener) => listener(event));
        });
      },
      onWebSocketClose: () => setConnected(false),
      onStompError: () => setConnected(false),
    });
    client.activate();
    return () => {
      void client.deactivate();
      setConnected(false);
    };
  }, [tenantId, token, queryClient]);

  return connected;
}
