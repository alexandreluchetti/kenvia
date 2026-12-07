import { Navigate, Route, Routes } from "react-router-dom";
import { useAuth } from "./lib/auth";
import { Layout } from "./components/Layout";
import { LoginPage } from "./pages/LoginPage";
import { ConversationsPage } from "./pages/ConversationsPage";
import { OrdersPage } from "./pages/OrdersPage";
import { MenuPage } from "./pages/MenuPage";
import { SettingsPage } from "./pages/SettingsPage";
import { PlatformPage } from "./pages/PlatformPage";

export function App() {
  const { user, loading } = useAuth();
  if (loading) {
    return <p className="p-8 text-sm text-muted-foreground">Carregando…</p>;
  }
  if (!user) {
    return (
      <Routes>
        <Route path="*" element={<LoginPage />} />
      </Routes>
    );
  }
  if (user.role === "PLATFORM_ADMIN") {
    return (
      <Routes>
        <Route element={<Layout />}>
          <Route path="/plataforma" element={<PlatformPage />} />
          <Route path="*" element={<Navigate to="/plataforma" replace />} />
        </Route>
      </Routes>
    );
  }
  const owner = user.role === "TENANT_OWNER";
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route path="/conversas" element={<ConversationsPage />} />
        <Route path="/conversas/:id" element={<ConversationsPage />} />
        <Route path="/pedidos" element={<OrdersPage />} />
        <Route path="/cardapio" element={<MenuPage canEdit={owner} />} />
        {owner && <Route path="/estabelecimento" element={<SettingsPage />} />}
        <Route path="*" element={<Navigate to="/pedidos" replace />} />
      </Route>
    </Routes>
  );
}
