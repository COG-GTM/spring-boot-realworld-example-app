# API reference

The backend serves the [RealWorld API](https://realworld-docs.netlify.app/specifications/backend/introduction/) over REST and a GraphQL API with the same functionality. Both run on the same port (default `8080`) without a path prefix.

- [Conventions](#conventions)
- [REST endpoints](#rest-endpoints)
- [Errors](#errors)
- [GraphQL](#graphql)

## Conventions

- **Authentication.** Send `Authorization: Token <jwt>`. Register and login issue a new token. `GET /user` and the GraphQL `me` query return the token that was sent with the request, so they do not refresh it. Tokens expire after `jwt.sessionTime` seconds (default 86400).
- **Body wrapping.** JSON request bodies are wrapped in a root key (`user`, `article`, `comment`), and responses use the same wrapping (`{"article": {...}}`, `{"articles": [...], "articlesCount": n}`).
- **Timestamps.** Timestamps are ISO-8601 strings in UTC, for example `2026-10-05T13:04:14.888Z`.
- **Auth column.** In the tables below, *optional* means the endpoint is public, but an authenticated caller gets viewer-specific fields (`favorited`, `following`) filled in.

## REST endpoints

### Users and authentication

| Method | Path | Auth | Request body | Success |
| --- | --- | --- | --- | --- |
| `POST` | `/users` | – | `{"user": {"email", "username", "password"}}` | `201` `{"user": {...}}` |
| `POST` | `/users/login` | – | `{"user": {"email", "password"}}` | `200` `{"user": {...}}` |
| `GET` | `/user` | required | – | `200` `{"user": {...}}` |
| `PUT` | `/user` | required | `{"user": {"email"?, "username"?, "password"?, "bio"?, "image"?}}` | `200` `{"user": {...}}` |

`user` object: `email`, `username`, `bio`, `image`, `token`. New users get the avatar from `image.default`.

Known issue: `PUT /user` (and the GraphQL `updateUser` mutation) stores a new `password` as plain text, while login compares against a BCrypt hash. After a password change, logging in with the new password fails with `422`.

### Profiles

| Method | Path | Auth | Success |
| --- | --- | --- | --- |
| `GET` | `/profiles/{username}` | optional | `200` `{"profile": {...}}` |
| `POST` | `/profiles/{username}/follow` | required | `200` `{"profile": {...}}` |
| `DELETE` | `/profiles/{username}/follow` | required | `200` `{"profile": {...}}`; `404` if the caller does not follow the user |

`profile` object: `username`, `bio`, `image`, `following`.

### Articles

| Method | Path | Auth | Notes | Success |
| --- | --- | --- | --- | --- |
| `GET` | `/articles` | optional | Query params: `tag`, `author`, `favorited` (username), `offset` (default 0), `limit` (default 20, max 100). Newest first. | `200` `{"articles": [...], "articlesCount": n}` |
| `GET` | `/articles/feed` | required | Articles by users the caller follows. `offset`, `limit` as above. The query has no `ORDER BY`, so order is not guaranteed. `offset`/`limit` apply to article-tag joined rows rather than articles, so with multi-tag articles a page can hold fewer articles and partial `tagList`s. | `200` same shape |
| `POST` | `/articles` | required | `{"article": {"title", "description", "body", "tagList"}}`. The title must produce a unique slug. Send `tagList` (use `[]` for no tags): omitting it currently causes a `500`. Omitting `title` also returns `500` instead of `422`, because the duplicate-slug validator calls `Article.toSlug(null)`. | `200` `{"article": {...}}` |
| `GET` | `/articles/{slug}` | optional | The slug `feed` is reserved: `GET /articles/feed` goes to the feed endpoint, so an article with that slug can't be fetched here. | `200` `{"article": {...}}` |
| `PUT` | `/articles/{slug}` | required, author only | `{"article": {"title"?, "description"?, "body"?}}`. A new title regenerates the slug. Tags cannot be updated. | `200` `{"article": {...}}` |
| `DELETE` | `/articles/{slug}` | required, author only | | `204` |
| `POST` | `/articles/{slug}/favorite` | required | | `200` `{"article": {...}}` |
| `DELETE` | `/articles/{slug}/favorite` | required | | `200` `{"article": {...}}` |

`article` object: `slug`, `title`, `description`, `body`, `tagList`, `createdAt`, `updatedAt`, `favorited`, `favoritesCount`, `author` (profile). The current implementation also serializes two fields that are not in the RealWorld spec: `id` and `cursor` (`{"data": "<updatedAt>"}`). Known issue: `GET /articles/{slug}` and the GraphQL `article` query return `favoritesCount: 0` to anonymous callers, because `ArticleQueryService.findBySlug` loads the count only for an authenticated user (lists always load it). Known issue: `ArticleMapper.update` does not write `updated_at`, so `updatedAt` stays equal to `createdAt` after an edit.

### Comments

| Method | Path | Auth | Notes | Success |
| --- | --- | --- | --- | --- |
| `GET` | `/articles/{slug}/comments` | optional | All comments, no pagination and no explicit order | `200` `{"comments": [...]}` |
| `POST` | `/articles/{slug}/comments` | required | `{"comment": {"body"}}` | `201` `{"comment": {...}}` |
| `DELETE` | `/articles/{slug}/comments/{id}` | required, comment author or article author | | `204` |

`comment` object: `id`, `body`, `createdAt`, `updatedAt`, `author` (profile), plus a non-spec `cursor` (`{"data": "<createdAt>"}`).

### Tags

| Method | Path | Auth | Success |
| --- | --- | --- | --- |
| `GET` | `/tags` | – | `200` `{"tags": ["..."]}` |

### Example session

```bash
# Register
curl -X POST localhost:8080/users -H 'Content-Type: application/json' \
  -d '{"user":{"email":"jake@example.com","username":"jake","password":"secret12"}}'

# Log in and capture the token (requires jq)
TOKEN=$(curl -s -X POST localhost:8080/users/login -H 'Content-Type: application/json' \
  -d '{"user":{"email":"jake@example.com","password":"secret12"}}' | jq -r .user.token)

# Create an article
curl -X POST localhost:8080/articles -H "Authorization: Token $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"article":{"title":"Hello","description":"First post","body":"...","tagList":["intro"]}}'

# List articles by tag
curl 'localhost:8080/articles?tag=intro&limit=10'
```

## Errors

| Status | When | Body |
| --- | --- | --- |
| `401` | Missing or invalid token on a protected route | empty |
| `403` | Authenticated but not allowed (updating or deleting someone else's article, or deleting a comment when you are neither its author nor the article's author) | Spring Boot default error JSON: `{"timestamp", "status", "error", "path"}` |
| `404` | Unknown article, comment or profile, or unfollowing a user you do not follow | Spring Boot default error JSON (same shape as `403`) |
| `422` | Validation failure | `{"errors": {"<field>": ["<message>", ...]}}` |
| `422` | Wrong email or password on login | `{"message": "invalid email or password"}` |

Validation example (`POST /users` with an invalid body):

```json
{"errors":{"email":["should be an email"],"username":["can't be empty"],"password":["can't be empty"]}}
```

## GraphQL

- **Endpoint:** `POST /graphql` (public; each resolver enforces authentication).
- **GraphiQL:** `GET /graphiql`.
- **Schema:** [`src/main/resources/schema/schema.graphqls`](../src/main/resources/schema/schema.graphqls).
- **Authentication:** send the same `Authorization: Token <jwt>` header as REST.

### Queries

| Field | Auth | Returns |
| --- | --- | --- |
| `article(slug: String!)` | optional | `Article` |
| `articles(first, after, last, before, authoredBy, favoritedBy, withTag)` | optional | `ArticlesConnection` |
| `feed(first, after, last, before)` | required (an anonymous call that passes `first` or `last` fails with an `INTERNAL` `NullPointerException` error; without either, the pagination `IllegalArgumentException` is raised first) | `ArticlesConnection` |
| `me` | required. The `Authorization` header must be present (otherwise an `INTERNAL` error); returns `null` if the token does not authenticate | `User` |
| `profile(username: String!)` | optional | `ProfilePayload` |
| `tags` | – | `[String]` |

Nested connections are also available: `Article.comments`, `Profile.articles`, `Profile.favorites` and `Profile.feed`. `Profile.feed` returns articles from the users that *the profile's owner* follows, not the caller's feed, and each article's `favorited` value is computed for the profile owner rather than the caller (`author.following` is still resolved for the caller).

### Mutations

| Mutation | Auth | Returns |
| --- | --- | --- |
| `createUser(input: CreateUserInput)` | – | `UserResult` (`UserPayload` or `Error` with per-field `errors`). `input` is nullable in the schema, but omitting it causes an `INTERNAL` `NullPointerException` error. |
| `login(email, password)` | – | `UserPayload` |
| `updateUser(changes: UpdateUserInput!)` | required | `UserPayload` |
| `followUser(username)` / `unfollowUser(username)` | required | `ProfilePayload` |
| `createArticle(input: CreateArticleInput!)` | required | `ArticlePayload` |
| `updateArticle(slug, changes: UpdateArticleInput!)` | required, author only | `ArticlePayload` |
| `favoriteArticle(slug)` / `unfavoriteArticle(slug)` | required | `ArticlePayload` |
| `deleteArticle(slug)` | required, author only | `DeletionStatus` |
| `addComment(slug, body)` | required | `CommentPayload`. Unlike REST, a blank `body` is not rejected and the comment is saved. Selecting `comment { article { ... } }` fails with an `INTERNAL` `ClassCastException` and nulls the comment (the comment is still saved); the same happens for `Comment.article` in `Article.comments` listings. |
| `deleteComment(slug, id)` | required, comment or article author | `DeletionStatus` |

### Pagination

Connections follow the Relay shape (`edges { cursor node }`, `pageInfo { startCursor endCursor hasNextPage hasPreviousPage }`):

- Pass `first` (with optional `after`) or `last` (with optional `before`). If neither is given, the field fails with an `INTERNAL` error wrapping `IllegalArgumentException`. If both are given, `first`/`after` win and `last`/`before` are ignored.
- Cursors are timestamps in epoch milliseconds: `updatedAt` for articles and `createdAt` for comments.
- `pageInfo` only reports the direction you paged in: with `first`, `hasPreviousPage` is always `false`; with `last`, `hasNextPage` is always `false` (`CursorPager`).
- Sizes above 1000 are capped at 1000. A size of 0 or less falls back to 20.
- Known issues: article cursors carry `updatedAt`, but the SQL filters and sorts on `created_at`. Today the two are always equal because edits never write `updated_at` (see below), but the cursor would drift if that were fixed. `Article.comments` does not apply a SQL `LIMIT`, so it can return more than `first`/`last` items. `feed` and `Profile.feed` apply the SQL `LIMIT` to article-tag joined rows, so with multi-tag articles a page can hold fewer articles and report no further page while more articles remain.

### Examples

```graphql
mutation {
  login(email: "jake@example.com", password: "secret12") {
    user { username token }
  }
}
```

```graphql
query {
  articles(first: 10, withTag: "intro") {
    edges {
      cursor
      node { slug title favoritesCount author { username following } }
    }
    pageInfo { hasNextPage endCursor }
  }
}
```

Mutations need the request to carry `Authorization: Token <jwt>`; the server keeps no session, so logging in through another call is not enough.

```graphql
mutation {
  createArticle(input: {title: "Hello GraphQL", description: "First post", body: "...", tagList: ["intro"]}) {
    article { slug createdAt }
  }
}
```

### GraphQL errors

- Login failure (`InvalidAuthenticationException`) → error with `errorType: UNAUTHENTICATED`.
- Validation failure (`ConstraintViolationException`) → `BAD_REQUEST` error whose `extensions` hold the per-field messages. `createUser` instead returns the `Error` union member as data.
- Missing authentication on mutations (`graphql.exception.AuthenticationException`; `updateUser` instead returns `null` with no error), the `first`/`last` check, and other exceptions → the DGS default handler, which returns `errorType: INTERNAL` with the Java exception in `message`.
