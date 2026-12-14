# API reference

The backend serves a REST API and a GraphQL API on the same port (default `8080`). Both use the same application services and the same JWT.

- [Authentication](#authentication)
- [REST API](#rest-api)
- [GraphQL API](#graphql-api)

## Authentication

- Register or log in to get a JWT (REST `POST /users`, `POST /users/login`; GraphQL `createUser`, `login`).
- Send it on later requests as `Authorization: Token <jwt>`. `JwtTokenFilter` reads the second space-separated part of the header, so `Bearer <jwt>` is accepted too.
- Tokens are HS512-signed, carry the user id as `sub`, and expire after `jwt.sessionTime` seconds (default 86400).
- Sessions are stateless. CSRF is disabled. CORS allows any origin with methods `HEAD, GET, POST, PUT, DELETE, PATCH` and headers `Authorization, Cache-Control, Content-Type`.

Access rules (`WebSecurityConfig`):

| Rule | Paths |
| --- | --- |
| Public | `OPTIONS *`, `/graphql`, `/graphiql`, `POST /users`, `POST /users/login`, `GET /articles/**`, `GET /profiles/**`, `GET /tags` |
| Authenticated | `GET /articles/feed` and every other request |

`/graphql` is public at the HTTP level. Individual mutations check for a user themselves (see [GraphQL authentication](#graphql-authentication)).

## REST API

Single-resource request and response bodies are wrapped in a root key (`user`, `article`, `comment`, `profile`), as in the RealWorld spec. Requests use `spring.jackson.deserialization.UNWRAP_ROOT_VALUE=true`, so the wrapper is required. List responses use top-level collection keys instead: `{ "articles": [...], "articlesCount": n }`, `{ "comments": [...] }` and `{ "tags": [...] }`.

Dates are ISO-8601 UTC strings, e.g. `2026-01-01T12:00:00.000Z`.

### Users

#### `POST /users` – register

```json
{ "user": { "email": "jake@example.com", "username": "jake", "password": "secret" } }
```

All three fields are required. `email` must be a valid email. `email` and `username` must be unused. Returns **201**:

```json
{ "user": { "email": "jake@example.com", "username": "jake", "bio": "", "image": "https://static.productionready.io/images/smiley-cyrus.jpg", "token": "<jwt>" } }
```

#### `POST /users/login` – log in

```json
{ "user": { "email": "jake@example.com", "password": "secret" } }
```

Returns **200** with the same `user` body. Wrong credentials return **422** `{"message": "invalid email or password"}`.

#### `GET /user` – current user (auth)

Returns the `user` body. `token` echoes the token from the request header.

#### `PUT /user` – update current user (auth)

```json
{ "user": { "email": "new@example.com", "username": "jake2", "password": "new", "bio": "I like to skateboard", "image": "https://..." } }
```

All fields are optional; empty values are ignored. **Warning:** a new `password` is currently stored as-is, without BCrypt hashing (`User.update`), and login compares against a BCrypt hash, so after a password change the user can no longer log in with either the old or the new password. GraphQL `updateUser` has the same problem.

All fields are optional. Empty or missing fields are left unchanged. A new `email`/`username` must not belong to another user.

### Profiles

Profile body:

```json
{ "profile": { "username": "jake", "bio": "", "image": "https://...", "following": false } }
```

| Method | Path | Auth | Notes |
| --- | --- | --- | --- |
| GET | `/profiles/{username}` | optional | `following` is `false` for anonymous callers |
| POST | `/profiles/{username}/follow` | required | Returns the profile with `following: true` |
| DELETE | `/profiles/{username}/follow` | required | **404** if the user doesn't exist or isn't followed |

### Articles

Article body:

```json
{
  "article": {
    "id": "a3f1…",
    "slug": "how-to-train-your-dragon",
    "title": "How to train your dragon",
    "description": "Ever wonder how?",
    "body": "It takes a Jacobian",
    "tagList": ["dragons", "training"],
    "createdAt": "2026-01-01T12:00:00.000Z",
    "updatedAt": "2026-01-01T12:00:00.000Z",
    "favorited": false,
    "favoritesCount": 0,
    "author": { "username": "jake", "bio": "", "image": "https://...", "following": false },
    "cursor": { "data": "2026-01-01T12:00:00.000Z" }
  }
}
```

`id` and `cursor` are serialized from `ArticleData` but are not part of the RealWorld spec.

| Method | Path | Auth | Notes |
| --- | --- | --- | --- |
| GET | `/articles` | optional | Query params `tag`, `author`, `favorited` (username), `offset` (default 0), `limit` (default 20, max 100). Newest first. Returns `{ "articles": [...], "articlesCount": n }` |
| GET | `/articles/feed` | required | Articles by followed users. `offset`, `limit`. Same list shape. `limit` counts article×tag rows, so tagged articles can make the page shorter than `limit` |
| POST | `/articles` | required | Body `{ "article": { "title", "description", "body", "tagList" } }`. `title`, `description`, `body` required. Always send `tagList` (use `[]` for no tags): omitting it currently returns **500** (NPE in the `Article` constructor). The slug derived from `title` must be unused. Returns **200** with the article |
| GET | `/articles/{slug}` | optional | **404** if not found |
| PUT | `/articles/{slug}` | author only | Body `{ "article": { "title"?, "description"?, "body"? } }`. Changing `title` changes the slug; a title whose slug is already taken currently fails with **500** (SQLite unique constraint) instead of 422. Tags can't be changed. **403** for non-authors |
| DELETE | `/articles/{slug}` | author only | **204**. **403** for non-authors. Only the `articles` row is deleted; its comments, tag links and favorites stay in the database |
| POST | `/articles/{slug}/favorite` | required | Returns the article |
| DELETE | `/articles/{slug}/favorite` | required | Returns the article |

The slug is the lower-cased title with each run of whitespace, `&`, `|`, `?`, `,`, `.`, `’`, `”` and characters in U+FE30–U+FFA0 replaced by a single `-` (`Article.toSlug`). For example, `"Hello, World?"` becomes `hello-world-`.

### Comments

Comment body:

```json
{ "comment": { "id": "c9…", "body": "Nice!", "createdAt": "…", "updatedAt": "…", "cursor": { "data": "…" }, "author": { "username": "jake", "bio": "", "image": "…", "following": false } } }
```

| Method | Path | Auth | Notes |
| --- | --- | --- | --- |
| GET | `/articles/{slug}/comments` | optional | `{ "comments": [...] }` |
| POST | `/articles/{slug}/comments` | required | Body `{ "comment": { "body": "…" } }` (required). Returns **201** |
| DELETE | `/articles/{slug}/comments/{id}` | comment author or article author | **204**. **403** otherwise |

### Tags

`GET /tags` returns `{ "tags": ["dragons", "training"] }`.

### Errors

| Status | When | Body |
| --- | --- | --- |
| 401 | Protected endpoint without a valid token | empty |
| 403 | Not the author (`NoAuthorizationException`) | Spring Boot default error JSON: `{ "timestamp", "status", "error", "path" }` |
| 404 | Unknown article/profile/comment (`ResourceNotFoundException`) | Spring Boot default error JSON, as above |
| 422 | Validation failure | `{ "errors": { "<field>": ["can't be empty", ...] } }` |
| 422 | Wrong login credentials | `{ "message": "invalid email or password" }` |

## GraphQL API

- `POST /graphql` with `{"query": "...", "variables": {...}}`
- GraphiQL IDE at `GET /graphiql`
- Schema: [`src/main/resources/schema/schema.graphqls`](../src/main/resources/schema/schema.graphqls). Java types and `DgsConstants` are generated from it at build time (`generateJava`).

### Queries

| Field | Arguments | Auth | Fetcher |
| --- | --- | --- | --- |
| `article` | `slug!` | optional | `ArticleDatafetcher.findArticleBySlug` |
| `articles` | `first`, `after`, `last`, `before`, `authoredBy`, `favoritedBy`, `withTag` | optional | `ArticleDatafetcher.getArticles` |
| `feed` | `first`, `after`, `last`, `before` | required (fails with an internal error when anonymous) | `ArticleDatafetcher.getFeed` |
| `me` | – | required (without an `Authorization` header it fails with an `INTERNAL` "Required header" error) | `MeDatafetcher.getMe` |
| `profile` | `username!` | optional | `ProfileDatafetcher.queryProfile` |
| `tags` | – | – | `TagDatafetcher.getTags` |

Nested fields resolved by their own fetchers:

- `Article.author`, `Comment.author`, `User.profile` → `ProfileDatafetcher`
- `Article.comments(first, after, last, before)` → `CommentDatafetcher.articleComments`
- `Profile.articles` (authored), `Profile.favorites` (favorited), `Profile.feed` (feed of articles by users that profile follows) → `ArticleDatafetcher`
- `Comment.article`, `ArticlePayload.article` → `ArticleDatafetcher`. Selecting `Comment.article` currently fails with an `INTERNAL` `ClassCastException`: `getCommentArticle` expects a `CommentData` in the local context but `CommentDatafetcher` passes a map.

### Mutations

| Mutation | Arguments | Returns | Auth |
| --- | --- | --- | --- |
| `createUser` | `input: CreateUserInput { email!, username!, password! }` (nullable in the schema but required in practice: omitting it returns an `INTERNAL` NullPointerException) | `UserResult` = `UserPayload` \| `Error` | – |
| `login` | `email!`, `password!` | `UserPayload` | – |
| `updateUser` | `changes: UpdateUserInput! { email, username, password, image, bio }` | `UserPayload` | required (returns `null` when anonymous) |
| `followUser` / `unfollowUser` | `username!` | `ProfilePayload` | required |
| `createArticle` | `input: CreateArticleInput! { title!, description!, body!, tagList }` | `ArticlePayload` | required |
| `updateArticle` | `slug!`, `changes: UpdateArticleInput! { title, description, body }` | `ArticlePayload` | author only |
| `favoriteArticle` / `unfavoriteArticle` | `slug!` | `ArticlePayload` | required |
| `deleteArticle` | `slug!` | `DeletionStatus { success }` | author only |
| `addComment` | `slug!`, `body!` | `CommentPayload` | required |
| `deleteComment` | `slug!`, `id!` | `DeletionStatus { success }` | comment or article author |

`UserPayload.user.token` is a freshly issued JWT.

### GraphQL authentication

Send the same `Authorization: Token <jwt>` header. Mutations that need a user throw `AuthenticationException` when there is none.

### Pagination

Connection fields (`ArticlesConnection`, `CommentsConnection`) use Relay-style cursors:

- Pass `first` (optionally with `after`) to page forward, or `last` (optionally with `before`) to page backward. Omitting both fails with `IllegalArgumentException`.
- Page size is capped at 1000 (`CursorPageParameter.MAX_LIMIT`).
- `feed` and `Profile.feed` apply the SQL `LIMIT` to article×tag rows, so tagged articles shorten the page and can make `hasNextPage` falsely `false`.
- `Article.comments` pages are not bounded by the requested size: the comment cursor query has no SQL `LIMIT` and `CommentQueryService` drops only one extra row. With 5 comments, `comments(first: 2)` currently returns 4 and skips one.
- A cursor is a timestamp in epoch milliseconds: `updatedAt` for articles, `createdAt` for comments.
- Article queries filter and sort by `created_at`, but article cursors carry `updatedAt`. For an article edited after creation the cursor doesn't match its sort key, so forward pages can repeat articles and backward pages can skip them.
- `pageInfo` has `startCursor`, `endCursor`, `hasNextPage`, `hasPreviousPage`.

### Errors

- Validation failures in `createUser` are returned as data: an `Error { message: "BAD_REQUEST", errors: [{ key, value }] }` member of `UserResult`.
- Other validation failures (`ConstraintViolationException`) become a `BAD_REQUEST` GraphQL error with the field messages in `extensions`.
- Wrong login credentials become an `UNAUTHENTICATED` GraphQL error.
- Anything else goes to DGS's default handler and comes back as `errorType: INTERNAL`. That includes `ResourceNotFoundException` (unknown slug/user) and `NoAuthorizationException` (e.g. deleting someone else's article), so GraphQL clients can't tell "not found" or "forbidden" from a server error by `errorType`.

### Example

Run these as two separate requests. GraphQL doesn't allow two unnamed operations in one document.

```graphql
mutation {
  login(email: "jake@example.com", password: "secret") {
    user { username token }
  }
}
```

```graphql
query {
  articles(first: 10, withTag: "dragons") {
    edges { cursor node { slug title favoritesCount author { username } } }
    pageInfo { hasNextPage endCursor }
  }
}
```
