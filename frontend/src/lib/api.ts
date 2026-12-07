// Thin fetch wrapper: JWT from the session, JSON in and out, ProblemDetail errors in pt-BR.

const TOKEN_KEY = "kenvia.session";

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
  }
}

let onUnauthorized: () => void = () => {};

/** Called once by the auth provider: an expired session sends the user back to the login. */
export function setUnauthorizedHandler(handler: () => void) {
  onUnauthorized = handler;
}

export function storedToken(): string | null {
  try {
    const raw = sessionStorage.getItem(TOKEN_KEY);
    if (!raw) return null;
    const session = JSON.parse(raw) as { token: string; expiresAt: string };
    return new Date(session.expiresAt).getTime() > Date.now() ? session.token : null;
  } catch {
    return null;
  }
}

export function storeToken(token: string, expiresAt: string) {
  try {
    sessionStorage.setItem(TOKEN_KEY, JSON.stringify({ token, expiresAt }));
  } catch {
    // private mode: the session lives in memory only
  }
}

export function clearToken() {
  try {
    sessionStorage.removeItem(TOKEN_KEY);
  } catch {
    // ignore
  }
}

export async function api<T>(path: string, init: { method?: string; body?: unknown } = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: "application/json" };
  const token = storedToken();
  if (token) headers.Authorization = `Bearer ${token}`;
  if (init.body !== undefined) headers["Content-Type"] = "application/json";

  const response = await fetch(path, {
    method: init.method ?? "GET",
    headers,
    body: init.body === undefined ? undefined : JSON.stringify(init.body),
  });

  if (response.status === 401 && path !== "/api/auth/login") {
    onUnauthorized();
  }
  if (!response.ok) {
    throw new ApiError(response.status, await errorMessage(response));
  }
  if (response.status === 204) return undefined as T;
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

async function errorMessage(response: Response): Promise<string> {
  try {
    const problem = (await response.json()) as { detail?: string; title?: string };
    if (problem.detail) return problem.detail;
  } catch {
    // not JSON
  }
  switch (response.status) {
    case 401:
      return "Sessão expirada. Entre de novo.";
    case 403:
      return "Você não tem permissão para isso.";
    case 404:
      return "Não encontrado.";
    default:
      return "Algo deu errado. Tente de novo.";
  }
}
