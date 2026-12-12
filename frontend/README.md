# Nallam HMS — Frontend

The web app for the Nallam Hospital Management System: a React single-page app that talks to the backend API under `/api/v1`.

## Stack

|           |                                                                  |
| --------- | ---------------------------------------------------------------- |
| Framework | React 19, TypeScript, React Router                               |
| Data      | TanStack Query                                                   |
| Forms     | React Hook Form with Zod validation                              |
| Build     | Vite                                                             |
| Tests     | Vitest, Testing Library                                          |
| Quality   | ESLint, Prettier, strict TypeScript                              |
| Serving   | Unprivileged Nginx (static files, `/api` proxied to the backend) |

## Run locally

Requirements: Node.js 24 (see `.nvmrc`) and the backend running on `http://localhost:8080`.

```bash
npm ci
npm run dev
```

Open `http://localhost:5173`. In development, Vite forwards `/api` to the backend, so the browser sees a single address.

## Check

```bash
npm run check
```

Runs the formatting check, lint, type check and all tests. Other scripts: `npm run build` (production build into `dist/`), `npm run format`, `npm run test:watch`.

## Deploy

```bash
docker build -t nallam-hms-web .
docker run -p 8080:8080 nallam-hms-web
```

The image builds the app and serves it with Nginx, which also forwards `/api` to the backend (see `nginx.conf.template`). Settings, read when the container starts:

| Variable       | Default           | Purpose                                                          |
| -------------- | ----------------- | ---------------------------------------------------------------- |
| `API_UPSTREAM` | `http://app:8080` | Where the backend is, e.g. `https://<api-service>.onrender.com`  |
| `REAL_IP_FROM` | `127.0.0.1/32`    | Address range of the proxy in front, allowed to name the visitor |
