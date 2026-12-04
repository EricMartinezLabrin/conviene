FROM node:22-alpine AS build
WORKDIR /app
RUN npm install --global pnpm@11.1.3
COPY admin/package.json admin/pnpm-lock.yaml admin/pnpm-workspace.yaml ./
RUN pnpm install --frozen-lockfile

# Public browser settings only. Never pass database credentials or Clerk secret keys.
ARG VITE_CLERK_PUBLISHABLE_KEY
ARG VITE_API_BASE_URL
ENV VITE_CLERK_PUBLISHABLE_KEY=${VITE_CLERK_PUBLISHABLE_KEY}
ENV VITE_API_BASE_URL=${VITE_API_BASE_URL}
RUN node -e "const k=process.env.VITE_CLERK_PUBLISHABLE_KEY||'';if(!/^pk_(test|live)_/.test(k))throw Error('VITE_CLERK_PUBLISHABLE_KEY is required');const u=new URL(process.env.VITE_API_BASE_URL);if(u.protocol!=='https:'||u.username||u.password||u.search||u.hash)throw Error('VITE_API_BASE_URL must be a public HTTPS API origin');"
COPY admin/index.html admin/tsconfig.json admin/vite.config.ts ./
COPY admin/src ./src
COPY admin/public ./public
RUN pnpm build

FROM nginxinc/nginx-unprivileged:1.28-alpine AS runtime
COPY admin/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD wget -q -O /dev/null http://127.0.0.1:8080/health || exit 1
