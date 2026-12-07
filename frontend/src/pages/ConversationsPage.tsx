import { useEffect, useRef, useState, type FormEvent } from "react";
import { Link, useParams } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Bot, Hand, Send, UserRound } from "lucide-react";
import { api } from "@/lib/api";
import type { ChatMessage, Conversation } from "@/lib/types";
import { formatPhone, formatTime } from "@/lib/format";
import { useAuth } from "@/lib/auth";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/input";
import { Feedback } from "@/components/ui/feedback";
import { cn } from "@/lib/utils";

export function ConversationsPage() {
  const { id } = useParams();
  const conversations = useQuery({
    queryKey: ["conversations"],
    queryFn: () => api<Conversation[]>("/api/conversations"),
  });
  const selected = conversations.data?.find((c) => c.id === id) ?? null;

  return (
    <div className="grid h-[calc(100vh-6rem)] gap-4 md:grid-cols-[20rem_1fr]">
      <aside className={cn("overflow-y-auto rounded-lg border border-border", id && "hidden md:block")}>
        {conversations.isLoading && <p className="p-4 text-sm text-muted-foreground">Carregando…</p>}
        <Feedback error={conversations.error} className="p-4" />
        {conversations.data?.length === 0 && (
          <p className="p-4 text-sm text-muted-foreground">Nenhuma conversa ainda.</p>
        )}
        <ul>
          {conversations.data?.map((c) => (
            <li key={c.id}>
              <Link
                to={`/conversas/${c.id}`}
                className={cn(
                  "flex flex-col gap-1 border-b border-border px-4 py-3 hover:bg-muted",
                  c.id === id && "bg-muted",
                )}
              >
                <span className="flex items-center gap-2">
                  <span className="truncate font-medium">{c.customerName ?? formatPhone(c.customerPhone)}</span>
                  {c.admin && <Badge variant="muted">Equipe</Badge>}
                  {c.botStatus === "PAUSED" && (
                    <Badge variant="warning">{c.assignedUserName ? `Com ${c.assignedUserName}` : "Aguardando atendente"}</Badge>
                  )}
                  <span className="ml-auto text-xs text-muted-foreground">{formatTime(c.lastMessageAt)}</span>
                </span>
                {c.lastMessage && (
                  <span className="truncate text-sm text-muted-foreground">
                    {c.lastMessage.senderType === "BOT" ? "🤖 " : c.lastMessage.senderType === "HUMAN" ? "Você: " : ""}
                    {c.lastMessage.content}
                  </span>
                )}
              </Link>
            </li>
          ))}
        </ul>
      </aside>
      <section className={cn("min-h-0 rounded-lg border border-border", !id && "hidden md:flex")}>
        {selected ? (
          <Chat conversation={selected} />
        ) : (
          <p className="m-auto p-8 text-sm text-muted-foreground">
            {id && conversations.data ? "Conversa não encontrada." : "Escolha uma conversa."}
          </p>
        )}
      </section>
    </div>
  );
}

function Chat({ conversation }: { conversation: Conversation }) {
  const queryClient = useQueryClient();
  const { user } = useAuth();
  const [text, setText] = useState("");
  const bottom = useRef<HTMLDivElement>(null);
  const messages = useQuery({
    queryKey: ["messages", conversation.id],
    queryFn: () => api<ChatMessage[]>(`/api/conversations/${conversation.id}/messages?limit=100`),
  });
  const paused = conversation.botStatus === "PAUSED";
  const mine = paused && conversation.assignedUserId === user?.id;

  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: ["conversations"] });
    void queryClient.invalidateQueries({ queryKey: ["messages", conversation.id] });
  };
  const takeOver = useMutation({
    mutationFn: () => api(`/api/conversations/${conversation.id}/take-over`, { method: "POST" }),
    onSuccess: refresh,
  });
  const handBack = useMutation({
    mutationFn: () => api(`/api/conversations/${conversation.id}/hand-back`, { method: "POST" }),
    onSuccess: refresh,
  });
  const reply = useMutation({
    mutationFn: (content: string) =>
      api(`/api/conversations/${conversation.id}/messages`, { method: "POST", body: { text: content } }),
    onSuccess: () => {
      setText("");
      refresh();
    },
  });

  useEffect(() => bottom.current?.scrollIntoView({ block: "end" }), [messages.data?.length, conversation.id]);

  function send(event: FormEvent) {
    event.preventDefault();
    if (text.trim()) reply.mutate(text);
  }

  return (
    <div className="flex h-full w-full flex-col">
      <header className="flex flex-wrap items-center gap-2 border-b border-border px-4 py-3">
        <Link to="/conversas" className="text-sm text-muted-foreground md:hidden">← Voltar</Link>
        <div className="flex flex-col">
          <span className="font-medium">{conversation.customerName ?? formatPhone(conversation.customerPhone)}</span>
          <span className="text-xs text-muted-foreground">{formatPhone(conversation.customerPhone)}</span>
        </div>
        <span className="ml-auto flex items-center gap-2">
          {paused ? (
            <>
              <Badge variant="warning">
                Robô pausado{conversation.assignedUserName ? ` · com ${conversation.assignedUserName}` : ""}
              </Badge>
              {!mine && (
                <Button size="sm" variant="outline" onClick={() => takeOver.mutate()} disabled={takeOver.isPending}>
                  <Hand className="h-4 w-4" aria-hidden /> Assumir conversa
                </Button>
              )}
              <Button size="sm" variant="secondary" onClick={() => handBack.mutate()} disabled={handBack.isPending}>
                <Bot className="h-4 w-4" aria-hidden /> Devolver ao bot
              </Button>
            </>
          ) : (
            <>
              <Badge>Robô atendendo</Badge>
              <Button size="sm" onClick={() => takeOver.mutate()} disabled={takeOver.isPending}>
                <Hand className="h-4 w-4" aria-hidden /> Assumir conversa
              </Button>
            </>
          )}
        </span>
        <Feedback error={takeOver.error ?? handBack.error} className="w-full" />
      </header>

      <div className="flex-1 space-y-2 overflow-y-auto p-4">
        {messages.isLoading && <p className="text-sm text-muted-foreground">Carregando…</p>}
        <Feedback error={messages.error} />
        {messages.data?.map((m) => <Bubble key={m.id} message={m} />)}
        <div ref={bottom} />
      </div>

      <form onSubmit={send} className="flex items-end gap-2 border-t border-border p-3">
        <Textarea
          value={text}
          onChange={(e) => setText(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === "Enter" && !e.shiftKey) send(e);
          }}
          placeholder={paused ? "Escreva para o cliente (Enter envia)" : "Assuma a conversa para responder"}
          disabled={!paused || reply.isPending}
          maxLength={4096}
          rows={2}
          aria-label="Mensagem para o cliente"
        />
        <Button type="submit" size="icon" disabled={!paused || !text.trim() || reply.isPending} aria-label="Enviar">
          <Send className="h-4 w-4" aria-hidden />
        </Button>
      </form>
      <Feedback error={reply.error} className="px-3 pb-2" />
    </div>
  );
}

function Bubble({ message }: { message: ChatMessage }) {
  const inbound = message.direction === "INBOUND";
  const who =
    message.senderType === "BOT" ? "Robô" : message.senderType === "HUMAN" ? (message.authorName ?? "Atendente") : null;
  return (
    <div className={cn("flex", inbound ? "justify-start" : "justify-end")}>
      <div
        className={cn(
          "max-w-[80%] whitespace-pre-wrap rounded-lg px-3 py-2 text-sm",
          inbound ? "bg-muted" : message.senderType === "HUMAN" ? "bg-primary/15" : "bg-secondary",
        )}
      >
        {who && (
          <span className="mb-1 flex items-center gap-1 text-xs font-medium text-muted-foreground">
            {message.senderType === "BOT" ? <Bot className="h-3 w-3" aria-hidden /> : <UserRound className="h-3 w-3" aria-hidden />}
            {who}
          </span>
        )}
        {message.content}
        <span className="mt-1 block text-right text-[10px] text-muted-foreground">
          {formatTime(message.createdAt)}
          {message.status === "PENDING" && " · enviando"}
          {message.status === "FAILED" && <span className="text-destructive"> · não enviada</span>}
        </span>
      </div>
    </div>
  );
}
