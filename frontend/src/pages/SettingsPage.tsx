import { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Plus, Trash2 } from "lucide-react";
import { api } from "@/lib/api";
import type { AdminPhone, DayOfWeek, DeliveryFee, OpeningHours, PaymentMethod, Profile, User } from "@/lib/types";
import { DAYS, PAYMENT_METHOD_LABEL, parseMoney } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input, Label } from "@/components/ui/input";
import { Feedback } from "@/components/ui/feedback";

/** Owner only: establishment data, hours, payment methods, delivery fees, admin numbers and team. */
export function SettingsPage() {
  return (
    <div className="grid max-w-5xl gap-4 lg:grid-cols-2">
      <ProfileCard />
      <div className="flex flex-col gap-4">
        <FeesCard />
        <AdminPhonesCard />
        <TeamCard />
      </div>
    </div>
  );
}

function ProfileCard() {
  const queryClient = useQueryClient();
  const profile = useQuery({ queryKey: ["profile"], queryFn: () => api<Profile>("/api/catalog/profile") });
  const [draft, setDraft] = useState<Profile | null>(null);
  const [saved, setSaved] = useState<string | null>(null);
  useEffect(() => setDraft(profile.data ?? null), [profile.data]);

  const save = useMutation({
    mutationFn: (body: Profile) => api<Profile>("/api/catalog/profile", { method: "PUT", body }),
    onSuccess: (data) => {
      queryClient.setQueryData(["profile"], data);
      setSaved("Dados salvos.");
    },
  });

  if (!draft) return <Card><CardContent><Feedback error={profile.error} /></CardContent></Card>;

  const hoursOf = (day: DayOfWeek) => draft.openingHours.find((h) => h.day === day);
  const setHours = (day: DayOfWeek, hours: OpeningHours | null) =>
    setDraft({
      ...draft,
      openingHours: [...draft.openingHours.filter((h) => h.day !== day), ...(hours ? [hours] : [])],
    });
  const toggleMethod = (method: PaymentMethod) =>
    setDraft({
      ...draft,
      paymentMethods: draft.paymentMethods.includes(method)
        ? draft.paymentMethods.filter((m) => m !== method)
        : [...draft.paymentMethods, method],
    });

  return (
    <Card>
      <CardHeader><CardTitle>Estabelecimento</CardTitle></CardHeader>
      <CardContent className="flex flex-col gap-3">
        <Field label="Nome exibido" value={draft.displayName ?? ""} onChange={(v) => setDraft({ ...draft, displayName: v })} />
        <Field label="Telefone" value={draft.phone ?? ""} onChange={(v) => setDraft({ ...draft, phone: v })} />
        <Field label="Endereço" value={draft.address ?? ""} onChange={(v) => setDraft({ ...draft, address: v })} />
        <fieldset className="flex flex-col gap-1.5">
          <legend className="mb-1 text-sm font-medium">Formas de pagamento</legend>
          {(Object.keys(PAYMENT_METHOD_LABEL) as PaymentMethod[]).map((method) => (
            <label key={method} className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={draft.paymentMethods.includes(method)} onChange={() => toggleMethod(method)} />
              {PAYMENT_METHOD_LABEL[method]}
            </label>
          ))}
        </fieldset>
        <fieldset className="flex flex-col gap-1.5">
          <legend className="mb-1 text-sm font-medium">Horário de funcionamento</legend>
          {DAYS.map(({ day, label }) => {
            const hours = hoursOf(day);
            return (
              <div key={day} className="flex flex-wrap items-center gap-2 text-sm">
                <label className="flex w-28 items-center gap-2">
                  <input type="checkbox" checked={!!hours}
                         onChange={(e) => setHours(day, e.target.checked ? { day, opensAt: "11:00", closesAt: "14:30" } : null)} />
                  {label}
                </label>
                {hours ? (
                  <>
                    <Input type="time" aria-label={`${label}: abre`} value={hours.opensAt.slice(0, 5)} className="w-28"
                           onChange={(e) => setHours(day, { ...hours, opensAt: e.target.value })} />
                    até
                    <Input type="time" aria-label={`${label}: fecha`} value={hours.closesAt.slice(0, 5)} className="w-28"
                           onChange={(e) => setHours(day, { ...hours, closesAt: e.target.value })} />
                  </>
                ) : (
                  <span className="text-muted-foreground">Fechado</span>
                )}
              </div>
            );
          })}
        </fieldset>
        <div className="flex items-center gap-3">
          <Button onClick={() => { setSaved(null); save.mutate(draft); }} disabled={save.isPending}>Salvar</Button>
          <Feedback error={save.error} success={saved} />
        </div>
      </CardContent>
    </Card>
  );
}

function FeesCard() {
  const queryClient = useQueryClient();
  const fees = useQuery({ queryKey: ["fees"], queryFn: () => api<DeliveryFee[]>("/api/catalog/delivery-fees") });
  const [rows, setRows] = useState<{ neighborhood: string; price: string }[]>([]);
  const [problem, setProblem] = useState<string | null>(null);
  const [saved, setSaved] = useState<string | null>(null);
  useEffect(
    () => setRows((fees.data ?? []).map((f) => ({ neighborhood: f.neighborhood, price: (f.feeCents / 100).toFixed(2).replace(".", ",") }))),
    [fees.data],
  );
  const save = useMutation({
    mutationFn: (body: DeliveryFee[]) => api<DeliveryFee[]>("/api/catalog/delivery-fees", { method: "PUT", body }),
    onSuccess: (data) => {
      queryClient.setQueryData(["fees"], data);
      setSaved("Taxas salvas.");
    },
  });

  function submit() {
    setSaved(null);
    const body: DeliveryFee[] = [];
    for (const row of rows) {
      const cents = parseMoney(row.price || "0");
      if (!row.neighborhood.trim()) return setProblem("Informe o bairro.");
      if (cents === null) return setProblem(`Taxa inválida para ${row.neighborhood}.`);
      body.push({ neighborhood: row.neighborhood.trim(), feeCents: cents });
    }
    setProblem(null);
    save.mutate(body);
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle>Taxas de entrega por bairro</CardTitle>
        <p className="text-xs text-muted-foreground">Bairro fora da lista: o robô avisa que a taxa será confirmada.</p>
      </CardHeader>
      <CardContent className="flex flex-col gap-2">
        {rows.map((row, i) => (
          <div key={i} className="flex items-center gap-2">
            <Input aria-label="Bairro" placeholder="Bairro" value={row.neighborhood}
                   onChange={(e) => setRows(rows.map((r, j) => j === i ? { ...r, neighborhood: e.target.value } : r))} />
            <Input aria-label="Taxa" placeholder="R$ 0,00" inputMode="decimal" value={row.price} className="w-28"
                   onChange={(e) => setRows(rows.map((r, j) => j === i ? { ...r, price: e.target.value } : r))} />
            <Button variant="ghost" size="icon" aria-label="Remover bairro" onClick={() => setRows(rows.filter((_, j) => j !== i))}>
              <Trash2 className="h-4 w-4" aria-hidden />
            </Button>
          </div>
        ))}
        <div className="flex flex-wrap items-center gap-2">
          <Button variant="outline" size="sm" onClick={() => setRows([...rows, { neighborhood: "", price: "" }])}>
            <Plus className="h-4 w-4" aria-hidden /> Bairro
          </Button>
          <Button size="sm" onClick={submit} disabled={save.isPending}>Salvar taxas</Button>
          <Feedback error={problem ?? save.error ?? fees.error} success={saved} />
        </div>
      </CardContent>
    </Card>
  );
}

function AdminPhonesCard() {
  const queryClient = useQueryClient();
  const phones = useQuery({ queryKey: ["admin-phones"], queryFn: () => api<AdminPhone[]>("/api/settings/admin-phones") });
  const [rows, setRows] = useState<AdminPhone[]>([]);
  const [saved, setSaved] = useState<string | null>(null);
  useEffect(() => setRows(phones.data ?? []), [phones.data]);
  const save = useMutation({
    mutationFn: (body: AdminPhone[]) => api<AdminPhone[]>("/api/settings/admin-phones", { method: "PUT", body }),
    onSuccess: (data) => {
      queryClient.setQueryData(["admin-phones"], data);
      setSaved("Números salvos.");
    },
  });
  return (
    <Card>
      <CardHeader>
        <CardTitle>Números administradores</CardTitle>
        <p className="text-xs text-muted-foreground">
          Recebem os avisos de pedidos e podem mandar o cardápio do dia pelo WhatsApp. Formato: 55 + DDD + número.
        </p>
      </CardHeader>
      <CardContent className="flex flex-col gap-2">
        {rows.map((row, i) => (
          <div key={i} className="flex items-center gap-2">
            <Input aria-label="Telefone" placeholder="5511999990000" inputMode="tel" value={row.phone}
                   onChange={(e) => setRows(rows.map((r, j) => j === i ? { ...r, phone: e.target.value } : r))} />
            <Input aria-label="Nome" placeholder="Nome" value={row.name ?? ""}
                   onChange={(e) => setRows(rows.map((r, j) => j === i ? { ...r, name: e.target.value } : r))} />
            <Button variant="ghost" size="icon" aria-label="Remover número" onClick={() => setRows(rows.filter((_, j) => j !== i))}>
              <Trash2 className="h-4 w-4" aria-hidden />
            </Button>
          </div>
        ))}
        <div className="flex flex-wrap items-center gap-2">
          <Button variant="outline" size="sm" onClick={() => setRows([...rows, { phone: "", name: "" }])}>
            <Plus className="h-4 w-4" aria-hidden /> Número
          </Button>
          <Button size="sm" disabled={save.isPending}
                  onClick={() => { setSaved(null); save.mutate(rows.map((r) => ({ phone: r.phone.replace(/\D/g, ""), name: r.name || null }))); }}>
            Salvar números
          </Button>
          <Feedback error={save.error ?? phones.error} success={saved} />
        </div>
      </CardContent>
    </Card>
  );
}

function TeamCard() {
  const queryClient = useQueryClient();
  const users = useQuery({ queryKey: ["users"], queryFn: () => api<User[]>("/api/users") });
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const create = useMutation({
    mutationFn: () => api<User>("/api/users", { method: "POST", body: { name, email, password, role: "TENANT_ATTENDANT" } }),
    onSuccess: () => {
      setName("");
      setEmail("");
      setPassword("");
      void queryClient.invalidateQueries({ queryKey: ["users"] });
    },
  });
  return (
    <Card>
      <CardHeader><CardTitle>Equipe</CardTitle></CardHeader>
      <CardContent className="flex flex-col gap-3">
        <ul className="text-sm">
          {users.data?.map((u) => (
            <li key={u.id} className="flex justify-between border-b border-border py-1">
              <span>{u.name}</span>
              <span className="text-muted-foreground">{u.role === "TENANT_OWNER" ? "Dono" : "Atendente"} · {u.email}</span>
            </li>
          ))}
        </ul>
        <form className="flex flex-col gap-2" onSubmit={(e) => { e.preventDefault(); create.mutate(); }}>
          <p className="text-sm font-medium">Novo atendente</p>
          <Input aria-label="Nome" placeholder="Nome" value={name} onChange={(e) => setName(e.target.value)} required />
          <Input aria-label="E-mail" type="email" placeholder="E-mail" value={email} onChange={(e) => setEmail(e.target.value)} required />
          <Input aria-label="Senha inicial" type="password" placeholder="Senha inicial (mín. 8)" minLength={8} value={password}
                 onChange={(e) => setPassword(e.target.value)} required />
          <Button type="submit" size="sm" className="self-start" disabled={create.isPending}>Criar atendente</Button>
          <Feedback error={create.error ?? users.error} />
        </form>
      </CardContent>
    </Card>
  );
}

function Field({ label, value, onChange }: { label: string; value: string; onChange: (value: string) => void }) {
  const id = label.toLowerCase().replace(/\s+/g, "-");
  return (
    <div className="flex flex-col gap-1.5">
      <Label htmlFor={id}>{label}</Label>
      <Input id={id} value={value} onChange={(e) => onChange(e.target.value)} />
    </div>
  );
}

