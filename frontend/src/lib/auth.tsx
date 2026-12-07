import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { api, clearToken, setUnauthorizedHandler, storedToken, storeToken } from "./api";
import type { LoginResponse, User } from "./types";

interface Auth {
  user: User | null;
  token: string | null;
  loading: boolean;
  login(email: string, password: string): Promise<User>;
  logout(): void;
}

const AuthContext = createContext<Auth | null>(null);

/**
 * Session in sessionStorage (per tab, gone when the tab closes): the JWT is short-lived and the panel has no
 * refresh token yet.
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [token, setToken] = useState<string | null>(() => storedToken());
  const [user, setUser] = useState<User | null>(null);
  const [loading, setLoading] = useState<boolean>(() => storedToken() !== null);

  const logout = useCallback(() => {
    clearToken();
    setToken(null);
    setUser(null);
    queryClient.clear();
  }, [queryClient]);

  useEffect(() => setUnauthorizedHandler(logout), [logout]);

  useEffect(() => {
    if (!token) {
      setLoading(false);
      return;
    }
    let cancelled = false;
    api<User>("/api/me")
      .then((me) => !cancelled && setUser(me))
      .catch(() => !cancelled && logout())
      .finally(() => !cancelled && setLoading(false));
    return () => {
      cancelled = true;
    };
  }, [token, logout]);

  const login = useCallback(async (email: string, password: string) => {
    const response = await api<LoginResponse>("/api/auth/login", { method: "POST", body: { email, password } });
    storeToken(response.accessToken, response.expiresAt);
    setUser(response.user);
    setToken(response.accessToken);
    return response.user;
  }, []);

  const value = useMemo(() => ({ user, token, loading, login, logout }), [user, token, loading, login, logout]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): Auth {
  const auth = useContext(AuthContext);
  if (!auth) throw new Error("useAuth outside AuthProvider");
  return auth;
}
