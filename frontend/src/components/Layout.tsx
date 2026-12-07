import { NavLink, Outlet } from "react-router-dom";
import { LogOut, MessageSquare, ClipboardList, UtensilsCrossed, Store, Building2 } from "lucide-react";
import { useAuth } from "@/lib/auth";
import { useRealtime } from "@/lib/realtime";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

const ROLE_LABEL = { PLATFORM_ADMIN: "Administrador", TENANT_OWNER: "Dono", TENANT_ATTENDANT: "Atendente" } as const;

export function Layout() {
  const { user, token, logout } = useAuth();
  const connected = useRealtime(user?.tenantId, token);
  const links =
    user?.role === "PLATFORM_ADMIN"
      ? [{ to: "/plataforma", label: "Estabelecimentos", icon: Building2 }]
      : [
          { to: "/pedidos", label: "Pedidos", icon: ClipboardList },
          { to: "/conversas", label: "Conversas", icon: MessageSquare },
          { to: "/cardapio", label: "Cardápio", icon: UtensilsCrossed },
          ...(user?.role === "TENANT_OWNER" ? [{ to: "/estabelecimento", label: "Estabelecimento", icon: Store }] : []),
        ];

  return (
    <div className="flex min-h-screen flex-col">
      <header className="flex flex-wrap items-center gap-2 border-b border-border px-4 py-2">
        <span className="mr-4 text-lg font-bold text-primary">Kenvia</span>
        <nav className="flex flex-wrap gap-1">
          {links.map(({ to, label, icon: Icon }) => (
            <NavLink
              key={to}
              to={to}
              className={({ isActive }) =>
                cn(
                  "flex items-center gap-1.5 rounded-md px-3 py-1.5 text-sm",
                  isActive ? "bg-primary/10 font-medium text-primary" : "text-muted-foreground hover:bg-muted",
                )
              }
            >
              <Icon className="h-4 w-4" aria-hidden />
              {label}
            </NavLink>
          ))}
        </nav>
        <div className="ml-auto flex items-center gap-3 text-sm">
          {user?.tenantId && (
            <span
              className={cn("flex items-center gap-1.5 text-xs", connected ? "text-primary" : "text-muted-foreground")}
              title={connected ? "Recebendo atualizações em tempo real" : "Reconectando…"}
            >
              <span className={cn("h-2 w-2 rounded-full", connected ? "bg-primary" : "bg-warning")} />
              {connected ? "Ao vivo" : "Reconectando"}
            </span>
          )}
          <span className="hidden text-muted-foreground sm:inline">
            {user?.name} · {user ? ROLE_LABEL[user.role] : ""}
          </span>
          <Button variant="ghost" size="sm" onClick={logout}>
            <LogOut className="h-4 w-4" aria-hidden /> Sair
          </Button>
        </div>
      </header>
      <main className="flex-1 p-4">
        <Outlet />
      </main>
    </div>
  );
}
