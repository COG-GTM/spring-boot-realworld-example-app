# API reference

The application exposes mostly the same functionality over REST and GraphQL. They are not identical: for example, GraphQL `Profile.feed` returns the feed of any profile owner, while REST `GET /articles/feed` only returns the signed-in caller's feed. Both are served from the root of the server (default http://localhost:8080) and share the same authentication.

## Authentication

Clients obtain a JWT from registration or login (REST `POST /users`, `POST /users/login`; GraphQL `createUser`, `login`) and send it on later requests:

    Authorization: Token <jwt>

[`JwtTokenFilter`](../src/main/java/io/spring/api/security/JwtTokenFilter.java) takes the second space-separated part of the header, validates it with [`DefaultJwtService`](../src/main/java/io/spring/infrastructure/service/DefaultJwtService.java) (HMAC key `jwt.secret`, lifetime `jwt.sessionTime` seconds; tokens are HS512 only when the key is at least 64 bytes, because JJWT picks HS256/HS384/HS512 from the key length), and loads the user whose id is the token's `sub` claim. Invalid or expired tokens are ignored, so the request continues as anonymous.

Access rules live in [`WebSecurityConfig`](../src/main/java/io/spring/api/security/WebSecurityConfig.java):

- Public: `OPTIONS` requests, `/graphql`, `/graphiql`, `POST /users`, `POST /users/login`, and `GET` on `/articles/**`, `/profiles/**` and `/tags`.
- `GET /articles/feed` requires authentication.
- Everything else requires authentication.

Unauthenticated access to a protected REST route returns `401`. GraphQL is always reachable; each resolver checks for a current user itself.

## REST

Request and response bodies are JSON wrapped in a root key (article lists use two top-level keys, `articles` and `articlesCount`), as in the [RealWorld spec](https://realworld-docs.netlify.app/specifications/backend/endpoints/). Timestamps are ISO-8601 in UTC.

### Users

Body columns and descriptions below list field names, not literal JSON. `?` marks an optional field, and all values are strings except `tagList`, which is an array of strings. For example, registration sends `{"user": {"email": "jake@example.com", "username": "jake", "password": "secret"}}`.

| Method | Path | Auth | Body | Success |
| --- | --- | --- | --- | --- |
| POST | `/users` | No | `{"user": {"email", "username", "password"}}` | `201` `{"user": {...}}` |
| POST | `/users/login` | No | `{"user": {"email", "password"}}` | `200` `{"user": {...}}` |
| GET | `/user` | Yes | | `200` `{"user": {...}}` |
| PUT | `/user` | Yes | `{"user": {"email"?, "username"?, "password"?, "bio"?, "image"?}}` | `200` `{"user": {...}}` |

A `user` object has `email`, `username`, `bio`, `image` and `token`. **Known bug:** changing `password` through `PUT /user` (or GraphQL `updateUser`) stores it unhashed, while login compares against a BCrypt hash, so the user can no longer log in with the new password. Fields sent as `null` or `""` are left unchanged (`User.update` skips empty values), so `bio` and `image` cannot be cleared once set. New users get the `image.default` avatar. Email and username must be unique. Wrong credentials on login return `422` with `{"message": "invalid email or password"}`.

### Profiles

| Method | Path | Auth | Success |
| --- | --- | --- | --- |
| GET | `/profiles/{username}` | Optional | `200` `{"profile": {...}}` |
| POST | `/profiles/{username}/follow` | Yes | `200` `{"profile": {...}}` |
| DELETE | `/profiles/{username}/follow` | Yes | `200` `{"profile": {...}}` |

A `profile` has `username`, `bio`, `image` and `following`. Unfollowing a user you do not follow returns `404`.

### Articles

| Method | Path | Auth | Success |
| --- | --- | --- | --- |
| GET | `/articles` | Optional | `200` `{"articles": [...], "articlesCount": n}` |
| GET | `/articles/feed` | Yes | `200` `{"articles": [...], "articlesCount": n}` |
| POST | `/articles` | Yes | `200` `{"article": {...}}` |
| GET | `/articles/{slug}` | Optional | `200` `{"article": {...}}` |
| PUT | `/articles/{slug}` | Yes, author only | `200` `{"article": {...}}` |
| DELETE | `/articles/{slug}` | Yes, author only | `204` |
| POST | `/articles/{slug}/favorite` | Yes | `200` `{"article": {...}}` |
| DELETE | `/articles/{slug}/favorite` | Yes | `200` `{"article": {...}}` |

- `GET /articles` query parameters: `tag`, `author` (username), `favorited` (username), `offset` (default `0`), `limit` (default `20`, max `100`). Results are newest first.
- `GET /articles/feed` returns articles by users the caller follows, with `offset` and `limit`. If the caller follows at least one user but the page is empty (followed users have no articles, or `offset` is past the end), it currently returns `500`: `ArticleFavoritesReadService.articlesFavoriteCount` renders `where id in` with no values. The GraphQL `feed` and `Profile.feed` connections share this path.
- Create body: `{"article": {"title", "description", "body", "tagList"}}`. `title`, `description` and `body` must not be blank, and the slug derived from the title must not already exist. A missing or `null` `title` returns `500` instead of `422`, because the duplicate-slug validator calls `Article.toSlug(null)`. Always send `tagList` (use `[]` for no tags): omitting it currently causes a `500`, because `Article` builds its tag set from a null list.
- Update body: `{"article": {"title"?, "description"?, "body"?}}`. Changing the title recomputes the slug from the new title; a change that only differs in letter case usually keeps the same slug (`toSlug` uses `String.toLowerCase()` with the JVM default locale, so on locales such as Turkish, `I` lowercases to `ı` and the slug can change). If the new slug matches another article's slug, the request currently fails with a `500` from the database unique constraint, not a `422`, because `UpdateArticleParam` has no duplicate-slug validator.
- An `article` has `slug`, `title`, `description`, `body`, `tagList`, `createdAt`, `updatedAt`, `favorited`, `favoritesCount` and `author` (a profile). The response also contains `id` and `cursor`, which are not part of the RealWorld spec. They are serialized from `ArticleData`. For anonymous callers, a single article (`GET /articles/{slug}`, GraphQL `article`) always reports `favoritesCount: 0`, because `ArticleQueryService.findBySlug` only loads the count for signed-in readers.

The slug is the lower-cased title with whitespace and some punctuation replaced by `-` ([`Article.toSlug`](../src/main/java/io/spring/core/article/Article.java)). An article titled `Feed` gets the slug `feed`, and `GET /articles/feed` always goes to the feed endpoint, so that article can't be fetched by slug over REST (it still appears in `GET /articles` lists). Anonymous callers get `401`.

### Comments

| Method | Path | Auth | Success |
| --- | --- | --- | --- |
| GET | `/articles/{slug}/comments` | Optional | `200` `{"comments": [...]}` |
| POST | `/articles/{slug}/comments` | Yes | `201` `{"comment": {...}}` |
| DELETE | `/articles/{slug}/comments/{id}` | Yes, comment author or article author | `204` |

Create body: `{"comment": {"body"}}`. A `comment` has `id`, `body`, `createdAt`, `updatedAt` and `author`, plus a non-spec `cursor` field serialized from `CommentData`.

### Tags

| Method | Path | Auth | Success |
| --- | --- | --- | --- |
| GET | `/tags` | No | `200` `{"tags": [...]}` |

### Errors

| Status | When | Body |
| --- | --- | --- |
| `400` | Malformed JSON, or a body missing the root key (e.g. `article`) | Spring Boot default error JSON |
| `401` | Protected route without a valid token | empty |
| `403` | Not allowed to modify the resource | Spring Boot default error JSON (`timestamp`, `status`, `error`, `path`) |
| `404` | Unknown slug, username or comment | Spring Boot default error JSON |
| `422` | Validation failure | `{"errors": {"<field>": ["<message>", ...]}}` |
| `422` | Wrong login credentials | `{"message": "invalid email or password"}` |

The `403`/`404` JSON body applies to API clients. A request that accepts `text/html` (such as a browser) gets Spring Boot's HTML "Whitelabel" error page instead, from `BasicErrorController`.

Validation errors are produced by [`CustomizeExceptionHandler`](../src/main/java/io/spring/api/exception/CustomizeExceptionHandler.java).

## GraphQL

- Endpoint: `POST /graphql`
- GraphiQL IDE: `GET /graphiql`. It currently renders blank, because it loads unversioned React UMD scripts from unpkg that no longer exist; use another client against `/graphql`.
- Schema: [`schema.graphqls`](../src/main/resources/schema/schema.graphqls)

Resolvers are in [`src/main/java/io/spring/graphql`](../src/main/java/io/spring/graphql). The `io.spring.graphql.types` classes and `DgsConstants` they use are generated from the schema by the DGS codegen Gradle plugin (`generateJava`, run automatically before `compileJava`).

### Queries

| Field | Arguments | Auth | Returns |
| --- | --- | --- | --- |
| `article` | `slug` | Optional | `Article` |
| `articles` | `first`/`after` or `last`/`before`, `authoredBy`, `favoritedBy`, `withTag` | Optional | `ArticlesConnection` |
| `feed` | `first`/`after` or `last`/`before` | Yes (anonymous calls fail with an internal error, not `UNAUTHENTICATED`) | `ArticlesConnection` |
| `me` | | Yes (without an `Authorization` header it returns `me: null` plus an internal error, because `MeDatafetcher.getMe` requires the header) | `User` |
| `profile` | `username` | Optional | `ProfilePayload` |
| `tags` | | No | `[String]` |

`Article.comments` and `Profile.articles`, `Profile.favorites` and `Profile.feed` are paginated connections that take only `first`, `after`, `last` and `before`; the `withTag`, `authoredBy` and `favoritedBy` filters exist only on `Query.articles`. `Profile.feed` is computed for the profile owner (`ArticleDatafetcher.userFeed` passes the owner, not the caller), so `favorited` on its items reflects the owner's state. `author.following` is still computed for the caller, because `ProfileDatafetcher.getAuthor` reloads the profile for the current user. REST has no equivalent: `GET /articles/feed` only returns the signed-in caller's own feed.

### Mutations

| Field | Arguments | Auth | Returns |
| --- | --- | --- | --- |
| `createUser` | `input: {email, username, password}` | No | `UserResult` (`UserPayload` or `Error`) |
| `login` | `email`, `password` | No | `UserPayload` |
| `updateUser` | `changes: {email, username, password, image, bio}` | Yes (anonymous calls return `null` with no error) | `UserPayload` |
| `followUser` / `unfollowUser` | `username` | Yes | `ProfilePayload` |
| `createArticle` | `input: {title, description, body, tagList}` | Yes | `ArticlePayload` |
| `updateArticle` | `slug`, `changes: {title, description, body}` | Yes, author only | `ArticlePayload` |
| `favoriteArticle` / `unfavoriteArticle` | `slug` | Yes | `ArticlePayload` |
| `deleteArticle` | `slug` | Yes, author only | `DeletionStatus` |
| `addComment` | `slug`, `body` | Yes (an empty `body` is accepted, unlike REST; selecting `comment { article }` fails after the comment is saved) | `CommentPayload` |
| `deleteComment` | `slug`, `id` | Yes, comment or article author | `DeletionStatus` |

`createUser` returns bean-validation problems as data (an `Error` with `message: "BAD_REQUEST"` and `errors: [{key, value}]`). The `input` argument itself is nullable in the schema, but omitting it or passing `null` causes an internal error, because `UserMutation.createUser` dereferences it before validation. If `email`, `username` or `password` is missing from `CreateUserInput`, GraphQL schema validation rejects the request and the error appears in the top-level `errors` array. Other mutations report errors in the standard GraphQL `errors` array: bad login credentials as `UNAUTHENTICATED`, and bean-validation failures as `BAD_REQUEST` with per-field messages in `extensions` ([`GraphQLCustomizeExceptionHandler`](../src/main/java/io/spring/graphql/exception/GraphQLCustomizeExceptionHandler.java)).

### Pagination

Connections follow the Relay style: `edges { cursor node }` plus `pageInfo { startCursor endCursor hasNextPage hasPreviousPage }`.

- Pass `first` (optionally with `after`) to page forward, or `last` (optionally with `before`) to page backward. Passing neither is an error. If both `first` and `last` are passed, `first` wins and `last`/`before` are silently ignored (despite the error text saying only one may be present).
- Article connections cap the page size at 1000. A `first`/`last` of `0` or less is ignored and the default of 20 is used, so `first: 0` still returns articles. Selecting `article` on a `Comment` (in `addComment` or `Article.comments`) currently fails and nulls the comment, because `ArticleDatafetcher.getCommentArticle` expects a `CommentData` local context but receives a map. `Article.comments` does not apply a row limit in SQL; it drops one row past `first`/`last` and returns everything else, so its page size is not enforced.
- A cursor is an epoch-millisecond timestamp string. `after`/`before` compare `created_at` strictly with no ID tie-breaker, so records that share the boundary timestamp are skipped. Article cursors encode `updatedAt` while the queries filter on `created_at`, so any article whose stored `updated_at` differs from `created_at` can be repeated or cause neighbours to be skipped at a page boundary (follow-up #2). Editing an article does not change this today, because updates never write `updated_at` (follow-up #4).
- `feed` and `Profile.feed` apply the SQL `limit` to article-tag join rows, so articles with several tags can shrink a page and make `hasNextPage` report `false` while older articles remain. The REST feed (`/articles/feed`) has the same problem: both `offset` and `limit` count article-tag join rows, so pages can be short and the same article can appear on consecutive pages, while `articlesCount` counts articles and so does not mark the end of the `offset` range. When the limit cuts through an article's tag rows, that article's `tagList` is silently missing some tags.

### Example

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
    edges {
      cursor
      node { slug title favoritesCount author { username } }
    }
    pageInfo { hasNextPage endCursor }
  }
}
```
