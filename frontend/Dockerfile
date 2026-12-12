# Build the React app, serve it with an unprivileged Nginx that also proxies /api to the app.
FROM node:24-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci --ignore-scripts
COPY . .
RUN npm run build

FROM nginxinc/nginx-unprivileged:1.29-alpine
# Filled in at start from the environment (nginx.conf.template). The defaults suit Docker Compose,
# where the API is the "app" container and no proxy sits in front.
ENV API_UPSTREAM=http://app:8080 \
    REAL_IP_FROM=127.0.0.1/32 \
    NGINX_ENTRYPOINT_LOCAL_RESOLVERS=1
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /src/dist /usr/share/nginx/html
EXPOSE 8080
