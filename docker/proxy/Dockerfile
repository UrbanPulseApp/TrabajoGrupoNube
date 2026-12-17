# Entry proxy (ADR-18): Nginx serves the React build and routes /api/** by prefix.
# The build context is the frontend folder:
#   docker build -f docker/proxy/Dockerfile frontend
# The routing rules (nginx.conf) are mounted by Docker Compose, so changing them only
# needs `docker compose restart proxy`, not a new image.

# --- Build stage: production build of the SPA ---
# Same Node major version as frontend/.nvmrc and CI.
FROM node:18-alpine AS build
WORKDIR /build
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# --- Runtime stage: static files served by Nginx ---
FROM nginx:1.28-alpine
COPY --from=build /build/dist /usr/share/nginx/html
