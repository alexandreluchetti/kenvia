import { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Plus, Trash2 } from "lucide-react";
import { api, ApiError } from "@/lib/api";
import type { Menu, MenuItem } from "@/lib/types";
import { formatMoney, isoDate, parseMoney } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input, Label, Textarea } from "@/components/ui/input";
import { Feedback } from "@/components/ui/feedback";
import { Badge } from "@/components/ui/badge";

/** Editable copy of an item: prices stay as typed until saved. */
export interface DraftItem {
  id?: string | null;
  name: string;
  description: string;
  options: { label: string; price: string }[];
}

function toDraft(item: MenuItem): DraftItem {
  return {
    id: item.id,
    name: item.name,
    description: item.description ?? "",
    options: item.options.map((o) => ({ label: o.label, price: (o.priceCents / 100).toFixed(2).replace(".", ",") })),
  };
}

const emptyItem = (): DraftItem => ({ name: "", description: "", options: [{ label: "", price: "" }] });

/** Validates the draft; returns the API payload or the first problem, in pt-BR. */
export function toMenuRequest(items: DraftItem[], notes: string): { items: MenuItem[]; notes: string | null } | string {
  if (items.length === 0) return "Adicione pelo menos um prato.";
  const result: MenuItem[] = [];
  for (const [i, item] of items.entries()) {
    if (!item.name.trim()) return `Dê um nome ao prato ${i + 1}.`;
    if (item.options.length === 0) return `"${item.name}" precisa de pelo menos um tamanho.`;
    const options = [];
    for (const option of item.options) {
      const cents = parseMoney(option.price);
      if (!option.label.trim()) return `Informe o tamanho em "${item.name}" (ex.: P, M, G).`;
      if (cents === null || cents <= 0) return `Preço inválido em "${item.name}" (${option.label}).`;
      options.push({ label: option.label.trim(), priceCents: cents });
    }
    result.push({ id: item.id ?? null, name: item.name.trim(), description: item.description.trim() || null, options });
  }
  return { items: result, notes: notes.trim() || null };
}

export function MenuPage({ canEdit }: { canEdit: boolean }) {
  const queryClient = useQueryClient();
  const [date, setDate] = useState(isoDate());
  const [copyFrom, setCopyFrom] = useState("");
  const [items, setItems] = useState<DraftItem[]>([]);
  const [notes, setNotes] = useState("");
  const [problem, setProblem] = useState<string | null>(null);
  const [saved, setSaved] = useState<string | null>(null);

  const menu = useQuery({
    queryKey: ["menu", date],
    queryFn: async () => {
      try {
        return await api<Menu>(`/api/catalog/menus/${date}`);
      } catch (e) {
        if (e instanceof ApiError && e.status === 404) return null;
        throw e;
      }
    },
  });

  useEffect(() => {
    setItems(menu.data ? menu.data.items.map(toDraft) : []);
    setNotes(menu.data?.notes ?? "");
    setProblem(null);
    setSaved(null);
  }, [menu.data]);

  const save = useMutation({
    mutationFn: (body: { items: MenuItem[]; notes: string | null }) =>
      api<Menu>(`/api/catalog/menus/${date}`, { method: "PUT", body }),
    onSuccess: (data) => {
      queryClient.setQueryData(["menu", date], data);
      setSaved("Cardápio salvo.");
    },
  });
  const copy = useMutation({
    mutationFn: () => api<Menu>(`/api/catalog/menus/${date}/copy-from/${copyFrom}`, { method: "POST" }),
    onSuccess: (data) => {
      queryClient.setQueryData(["menu", date], data);
      setSaved("Cardápio copiado.");
    },
  });

  function submit() {
    setSaved(null);
    const request = toMenuRequest(items, notes);
    if (typeof request === "string") {
      setProblem(request);
      return;
    }
    setProblem(null);
    save.mutate(request);
  }

  const update = (index: number, change: Partial<DraftItem>) =>
    setItems((current) => current.map((item, i) => (i === index ? { ...item, ...change } : item)));

  return (
    <div className="flex max-w-3xl flex-col gap-4">
      <div className="flex flex-wrap items-center gap-3">
        <h1 className="text-xl font-semibold">Cardápio do dia</h1>
        <Input type="date" value={date} onChange={(e) => setDate(e.target.value || isoDate())} className="w-40" />
        {menu.data && (
          <Badge variant="muted">{menu.data.source === "WHATSAPP" ? "Enviado pelo WhatsApp" : "Feito no painel"}</Badge>
        )}
      </div>
      <Feedback error={menu.error} />
      {menu.data === null && <p className="text-sm text-muted-foreground">Ainda não há cardápio para este dia.</p>}

      {canEdit && (
        <div className="flex flex-wrap items-end gap-2">
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="copy-from">Copiar de outro dia</Label>
            <Input id="copy-from" type="date" value={copyFrom} onChange={(e) => setCopyFrom(e.target.value)} className="w-40" />
          </div>
          <Button variant="outline" disabled={!copyFrom || copy.isPending} onClick={() => copy.mutate()}>
            Copiar
          </Button>
          <Feedback error={copy.error} />
        </div>
      )}

      {items.map((item, index) => (
        <Card key={index}>
          <CardHeader className="flex-row items-center gap-2">
            <CardTitle className="flex-1">
              {canEdit ? (
                <Input aria-label="Nome do prato" placeholder="Nome do prato" value={item.name}
                       onChange={(e) => update(index, { name: e.target.value })} />
              ) : item.name}
            </CardTitle>
            {canEdit && (
              <Button variant="ghost" size="icon" aria-label="Remover prato"
                      onClick={() => setItems((c) => c.filter((_, i) => i !== index))}>
                <Trash2 className="h-4 w-4" aria-hidden />
              </Button>
            )}
          </CardHeader>
          <CardContent className="flex flex-col gap-2">
            {canEdit ? (
              <Input aria-label="Descrição" placeholder="Descrição (opcional)" value={item.description}
                     onChange={(e) => update(index, { description: e.target.value })} />
            ) : item.description && <p className="text-sm text-muted-foreground">{item.description}</p>}
            {item.options.map((option, o) => (
              <div key={o} className="flex items-center gap-2">
                {canEdit ? (
                  <>
                    <Input aria-label="Tamanho" placeholder="Tamanho (P, M, G)" value={option.label} className="w-40"
                           onChange={(e) => update(index, { options: item.options.map((x, j) => j === o ? { ...x, label: e.target.value } : x) })} />
                    <Input aria-label="Preço" placeholder="R$ 0,00" value={option.price} inputMode="decimal" className="w-32"
                           onChange={(e) => update(index, { options: item.options.map((x, j) => j === o ? { ...x, price: e.target.value } : x) })} />
                    <Button variant="ghost" size="icon" aria-label="Remover tamanho"
                            onClick={() => update(index, { options: item.options.filter((_, j) => j !== o) })}>
                      <Trash2 className="h-4 w-4" aria-hidden />
                    </Button>
                  </>
                ) : (
                  <span className="text-sm">{option.label} — {formatMoney(parseMoney(option.price))}</span>
                )}
              </div>
            ))}
            {canEdit && (
              <Button variant="ghost" size="sm" className="self-start"
                      onClick={() => update(index, { options: [...item.options, { label: "", price: "" }] })}>
                <Plus className="h-4 w-4" aria-hidden /> Tamanho
              </Button>
            )}
          </CardContent>
        </Card>
      ))}

      {canEdit && (
        <>
          <Button variant="outline" className="self-start" onClick={() => setItems((c) => [...c, emptyItem()])}>
            <Plus className="h-4 w-4" aria-hidden /> Prato
          </Button>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="notes">Observações</Label>
            <Textarea id="notes" value={notes} onChange={(e) => setNotes(e.target.value)}
                      placeholder="Ex.: acompanha arroz, feijão e salada" />
          </div>
          <div className="flex items-center gap-3">
            <Button onClick={submit} disabled={save.isPending}>Salvar cardápio</Button>
            <Feedback error={problem ?? save.error} success={saved} />
          </div>
        </>
      )}
    </div>
  );
}
