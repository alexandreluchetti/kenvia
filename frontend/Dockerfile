# Panel: static build served by nginx, which proxies the API and the WebSocket to the app (same origin, no CORS).
FROM node:22-alpine AS build
WORKDIR /panel
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /panel/dist /usr/share/nginx/html
EXPOSE 80
