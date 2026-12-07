# Kenvia · Painel

React + TypeScript + Vite, TanStack Query, Tailwind (componentes no estilo shadcn/ui em `src/components/ui`) e STOMP sobre WebSocket para o tempo real.

```bash
npm install
npm run dev        # http://localhost:5173, com proxy de /api e /ws para o backend
npm test           # testes unitários (Vitest)
npm run build      # checagem de tipos + bundle de produção
```

- O backend padrão do proxy é `http://localhost:8082`. Para outra porta: `KENVIA_BACKEND_URL=http://localhost:8080 npm run dev`.
- No `docker compose`, o serviço `panel` serve o build pelo nginx em `http://localhost:${KENVIA_PANEL_PORT:-3000}`.
- O JWT fica no `sessionStorage` da aba e vai no header `Authorization` (REST) e no frame `CONNECT` (STOMP).
