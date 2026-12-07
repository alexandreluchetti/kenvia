import { useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import type { ChannelConnection, Tenant } from "@/lib/types";
import { formatDateTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Feedback } from "@/components/ui/feedback";
import { Badge } from "@/components/ui/badge";

/** Platform administrator: establishments and their WhatsApp number (QR code of the Evolution API). */
export function PlatformPage() {
  const tenants = useQuery({ queryKey: ["tenants"], queryFn: () => api<Tenant[]>("/api/platform/tenants") });
  const [qr, setQr] = useState<{ tenant: Tenant; connection: ChannelConnection } | null>(null);
  const connect = useMutation({
    mutationFn: (tenant: Tenant) =>
      api<ChannelConnection>(`/api/platform/tenants/${tenant.id}/whatsapp/connect`, { method: "POST" })
        .then((connection) => ({ tenant, connection })),
    onSuccess: setQr,
  });

  return (
    <div className="grid max-w-5xl gap-4 lg:grid-cols-[1fr_22rem]">
      <Card>
        <CardHeader><CardTitle>Estabelecimentos</CardTitle></CardHeader>
        <CardContent>
          <Feedback error={tenants.error ?? connect.error} />
          <table className="w-full text-sm">
            <thead className="text-left text-muted-foreground">
              <tr><th className="py-1">Nome</th><th>Slug</th><th>Criado</th><th /></tr>
            </thead>
            <tbody>
              {tenants.data?.map((t) => (
                <tr key={t.id} className="border-t border-border">
                  <td className="py-2">{t.name} {t.status !== "ACTIVE" && <Badge variant="muted">{t.status}</Badge>}</td>
                  <td className="text-muted-foreground">{t.slug}</td>
                  <td className="text-muted-foreground">{formatDateTime(t.createdAt)}</td>
                  <td className="text-right">
                    <Button size="sm" variant="outline" onClick={() => connect.mutate(t)} disabled={connect.isPending}>
                      Conectar WhatsApp
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </CardContent>
      </Card>
      <div className="flex flex-col gap-4">
        {qr && (
          <Card>
            <CardHeader>
              <CardTitle>WhatsApp · {qr.tenant.name}</CardTitle>
              <p className="text-xs text-muted-foreground">
                Use um número de teste: a API não oficial tem risco de banimento.
              </p>
            </CardHeader>
            <CardContent className="flex flex-col items-center gap-2 text-sm">
              {qr.connection.status === "CONNECTED" ? (
                <Badge>Conectado</Badge>
              ) : qr.connection.qrCodeBase64 ? (
                <>
                  <img alt="QR code do WhatsApp" className="w-56"
                       src={qr.connection.qrCodeBase64.startsWith("data:") ? qr.connection.qrCodeBase64 : `data:image/png;base64,${qr.connection.qrCodeBase64}`} />
                  <p className="text-center text-muted-foreground">
                    No celular: WhatsApp → Aparelhos conectados → Conectar aparelho. Se expirar, clique de novo.
                  </p>
                </>
              ) : (
                <p className="text-muted-foreground">Sem QR no momento. Tente de novo em alguns segundos.</p>
              )}
            </CardContent>
          </Card>
        )}
        <NewTenantCard />
      </div>
    </div>
  );
}

function NewTenantCard() {
  const queryClient = useQueryClient();
  const [form, setForm] = useState({ name: "", slug: "", ownerName: "", ownerEmail: "", ownerPassword: "" });
  const [created, setCreated] = useState<string | null>(null);
  const create = useMutation({
    mutationFn: () => api("/api/platform/tenants", { method: "POST", body: { ...form, verticalId: "restaurant" } }),
    onSuccess: () => {
      setCreated(`${form.name} criado. O dono entra com ${form.ownerEmail}.`);
      setForm({ name: "", slug: "", ownerName: "", ownerEmail: "", ownerPassword: "" });
      void queryClient.invalidateQueries({ queryKey: ["tenants"] });
    },
  });
  const set = (key: keyof typeof form) => (e: React.ChangeEvent<HTMLInputElement>) =>
    setForm({ ...form, [key]: e.target.value });

  function submit(event: FormEvent) {
    event.preventDefault();
    setCreated(null);
    create.mutate();
  }

  return (
    <Card>
      <CardHeader><CardTitle>Novo restaurante</CardTitle></CardHeader>
      <CardContent>
        <form className="flex flex-col gap-2" onSubmit={submit}>
          <Input aria-label="Nome" placeholder="Nome do restaurante" value={form.name} onChange={set("name")} required />
          <Input aria-label="Slug" placeholder="slug (ex.: marmitaria-da-ana)" pattern="[a-z0-9-]+" value={form.slug}
                 onChange={set("slug")} required />
          <Input aria-label="Nome do dono" placeholder="Nome do dono" value={form.ownerName} onChange={set("ownerName")} required />
          <Input aria-label="E-mail do dono" type="email" placeholder="E-mail do dono" value={form.ownerEmail}
                 onChange={set("ownerEmail")} required />
          <Input aria-label="Senha inicial" type="password" placeholder="Senha inicial (mín. 8)" minLength={8}
                 value={form.ownerPassword} onChange={set("ownerPassword")} required />
          <Button type="submit" size="sm" className="self-start" disabled={create.isPending}>Criar</Button>
          <Feedback error={create.error} success={created} />
        </form>
      </CardContent>
    </Card>
  );
}
