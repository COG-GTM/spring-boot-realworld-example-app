# RealWorld Frontend

Optional React client for the Spring Boot RealWorld backend in this repository. It uses the **REST** API only (not GraphQL).

## Features

- Register, log in, and keep the JWT in `localStorage`; edit your settings (`/settings`)
- Global feed and "Your Feed" (followed authors) tabs, with tag filtering; the first 20 articles are shown, there is no pagination UI
- Create, edit and delete your own articles; the body is shown as plain text (no Markdown rendering)
- Favorite / unfavorite articles, follow / unfollow authors
- Add, view and delete comments
- Profile pages listing a user's articles

## Tech stack

- React 18 + TypeScript 5
- Vite 5 (dev server on port 3000)
- React Router 6
- Axios
- Tailwind CSS 3 (via PostCSS)

## Getting started

### Prerequisites

- Node.js 18.18+ or 20+, and npm (the locked `@typescript-eslint` packages require `^18.18.0 || >=20.0.0`)
- The backend running on http://localhost:8080 (see the [root README](../README.md))

### Install and run

```bash
cd frontend
npm install
npm run dev      # http://localhost:3000
```

### Configuration

The API base URL comes from `VITE_API_BASE_URL` and defaults to `http://localhost:8080`. To change it, copy `.env.example` to `.env` and edit the value.

### Scripts

| Script | What it does |
| --- | --- |
| `npm run dev` | Start the Vite dev server |
| `npm run build` | Type-check with `tsc`, then build to `dist/` |
| `npm run preview` | Serve the production build |
| `npm run lint` | Run ESLint |

Known issues: `npm run build` currently fails type-checking on unused `React` imports (TS6133) in a few files, and `npm run lint` fails because the project has no ESLint configuration file.

## Routes

| Path | Page |
| --- | --- |
| `/` | Home (global feed / your feed, tags) |
| `/login`, `/register` | Authentication |
| `/article/:slug` | Article with comments |
| `/profile/:username` | Profile and the user's articles |
| `/editor`, `/editor/:slug` | New / edit article |
| `/settings` | Current user settings, logout |

## API usage

All calls are in [`src/services/api.ts`](src/services/api.ts) and send `Authorization: Token <jwt>` when logged in:

- **Users**: `POST /users/login`, `POST /users`, `GET /user`, `PUT /user`
- **Articles**: `GET /articles`, `GET /articles/feed`, `POST /articles`, `GET/PUT/DELETE /articles/{slug}`, `POST/DELETE /articles/{slug}/favorite`
- **Comments**: `GET/POST /articles/{slug}/comments`, `DELETE /articles/{slug}/comments/{id}`
- **Profiles**: `GET /profiles/{username}`, `POST/DELETE /profiles/{username}/follow`
- **Tags**: `GET /tags`

See [`../docs/API.md`](../docs/API.md) for the endpoint reference.

## Project structure

```
frontend/
├── src/
│   ├── components/     # ArticleCard, CommentForm, CommentList, Header, TagList
│   ├── pages/          # Home, Login, Register, ArticleView, ArticleEditor, Profile, Settings
│   ├── services/api.ts # Axios client and API functions
│   ├── hooks/useAuth.ts# auth context
│   ├── types/          # TypeScript interfaces
│   └── App.tsx         # routes
├── package.json
├── vite.config.ts
├── tailwind.config.js
└── tsconfig.json
```
