# Architecture

This document describes how the backend is put together. For endpoint details see [API.md](API.md); for setup see the [README](../README.md).

## Layers

```
          REST (Spring MVC)            GraphQL (Netflix DGS)
          io.spring.api                io.spring.graphql
                 \                          /
                  \                        /
            application (io.spring.application)
            - query services  -> read DTOs (application/data)
            - command services -> domain entities
                  |                        |
     core (io.spring.core)        infrastructure (io.spring.infrastructure)
     entities, repository         MyBatis repositories, read services,
     interfaces, domain services  DefaultJwtService
                                           |
                                   SQLite (Flyway schema)
```

- **`api`** and **`graphql`** are two adapters over the same application layer. They translate HTTP/GraphQL input into params, call application/core code, and shape the response. Both contain some logic of their own, such as authorization checks with `AuthorizationService` and building pagination parameters.
- **`application`** holds the use cases:
  - Write side: `ArticleCommandService` and `UserService`. Both are `@Validated`, so `NewArticleParam`, `UpdateArticleParam`, `RegisterParam` and `UpdateUserParam` are checked by Bean Validation, including custom constraints for duplicate slugs, emails and usernames (`application/article`, `application/user`). Exception: `UpdateUserCommand` does not cascade to `UpdateUserParam`, so its `@Email` check runs only on REST (`CurrentUserApi` validates the param itself); GraphQL `updateUser` accepts a malformed email.
  - Read side: `ArticleQueryService`, `CommentQueryService`, `ProfileQueryService`, `UserQueryService`, `TagsQueryService`. They return DTOs from `application/data` (`ArticleData`, `CommentData`, `ProfileData`, `UserData`, ...), not domain entities.
- **`core`** contains the domain model and has no Spring MVC/DGS dependencies:
  - Entities: `Article` (with `Tag`), `Comment`, `ArticleFavorite`, `User`, `FollowRelation`.
  - Repository interfaces: `ArticleRepository`, `CommentRepository`, `ArticleFavoriteRepository`, `UserRepository`.
  - Domain services: `AuthorizationService` (who may edit/delete articles and comments) and the `JwtService` interface.
- **`infrastructure`** implements the core interfaces with MyBatis, plus `DefaultJwtService`.

## CQRS-style reads and writes

Writes and reads go through different MyBatis interfaces:

| Side | Java | XML | Used by |
| --- | --- | --- | --- |
| Write | `infrastructure/mybatis/mapper/*Mapper` | `mapper/ArticleMapper.xml`, `UserMapper.xml`, `CommentMapper.xml`, `ArticleFavoriteMapper.xml` | `infrastructure/repository/MyBatis*Repository` (implementations of the core repositories) |
| Read | `infrastructure/mybatis/readservice/*ReadService`, `UserRelationshipQueryService` | `mapper/ArticleReadService.xml`, `CommentReadService.xml`, `UserReadService.xml`, `TagReadService.xml`, `ArticleFavoritesReadService.xml`, `UserRelationshipQueryService.xml`, shared result maps in `TransferData.xml` | application query services |

Article list reads work in two steps: the read service first selects the matching article IDs (filtered by tag/author/favoriter, with offset or cursor paging), then loads the full `ArticleData` rows for those IDs. `ArticleQueryService.fillExtraInfo` then adds per-user data: favorite counts, whether the current user favorited each article, and whether they follow each author.

Repositories use an upsert-style `save`: e.g. `MyBatisArticleRepository.save` inserts when the ID is unknown (creating missing tags and article–tag links) and updates otherwise. It is the only `@Transactional` method in the code base.

## Persistence

- SQLite via `org.xerial:sqlite-jdbc`. The app uses `jdbc:sqlite:dev.db` (a file in the working directory); tests annotated with `@ActiveProfiles("test")` use in-memory SQLite (`application-test.properties`). `RealworldApplicationTests` uses the default profile and therefore opens `dev.db`.
- The schema is created by Flyway from `src/main/resources/db/migration/V1__create_tables.sql`: `users`, `articles`, `article_favorites`, `follows`, `tags`, `article_tags`, `comments`.
- IDs are random UUID strings generated in the domain entities.
- Uniqueness is enforced for `users.username`, `users.email`, `articles.slug` and the `article_favorites` (article, user) pair. There are no foreign keys, so deleting an article does not remove its comments, tag links or favorites.
- `DateTimeHandler` maps Joda `DateTime` to SQL timestamps. `JacksonCustomizations` serializes `DateTime` as ISO-8601 UTC in JSON.

## Security

- `WebSecurityConfig` sets up a stateless Spring Security chain (CSRF disabled, no HTTP session, CORS open to any origin) and decides which REST routes are public. `/graphql` and `/graphiql` are always permitted at the HTTP layer; GraphQL resolvers check the user themselves.
- `JwtTokenFilter` runs before `UsernamePasswordAuthenticationFilter`. It takes the second space-separated token of the `Authorization` header, asks `JwtService` for the subject (user ID), loads the `User` and puts it into the `SecurityContext`.
- REST controllers receive the user with `@AuthenticationPrincipal User`. GraphQL code reads it with `SecurityUtil.getCurrentUser()`.
- `DefaultJwtService` signs tokens with HS512 using `jwt.secret`, puts the user ID in `sub`, and sets expiry to now + `jwt.sessionTime` seconds.
- Registration hashes passwords with the `BCryptPasswordEncoder` bean defined in `WebSecurityConfig`, and login checks them with it. Password updates are **not** hashed (`UserService.updateUser` → `User.update` stores the raw value), so login fails afterwards (see Known issues).

## GraphQL with DGS

- Schema-first: `src/main/resources/schema/schema.graphqls` is the source of truth.
- The `com.netflix.dgs.codegen` Gradle plugin (`generateJava`, runs before `compileJava`) generates `io.spring.graphql.types.*` and `io.spring.graphql.DgsConstants` into `build/generated`. These classes are not checked in, so an IDE needs a Gradle build before the project compiles.
- Root fields are resolved by `@DgsQuery`/`@DgsData`/`@DgsMutation` methods in `ArticleDatafetcher`, `CommentDatafetcher`, `MeDatafetcher`, `ProfileDatafetcher`, `TagDatafetcher`, `ArticleMutation`, `CommentMutation`, `RelationMutation` and `UserMutation`.
- Nested fields (e.g. `Article.author`, `Article.comments`, `Profile.articles`, `User.profile`) have their own data fetchers. They pass the parent's DTO down through DGS local context (`DataFetcherResult.localContext`) so the child fetcher can look up related data.
- `GraphQLCustomizeExceptionHandler` turns `ConstraintViolationException` into `BAD_REQUEST` errors and `InvalidAuthenticationException` into `UNAUTHENTICATED`; everything else falls through to the DGS default handler (`INTERNAL`).

## Pagination

| | REST | GraphQL |
| --- | --- | --- |
| Model | offset/limit (`Page`) | Relay cursor connections (`CursorPageParameter`, `CursorPager`) |
| Default size | 20 | none: `first` or `last` is required (resolvers throw otherwise) |
| Max size | 100 | 1000 |
| Cursor | – | `DateTimeCursor` (epoch millis of `updatedAt` for articles, `createdAt` for comments). Article SQL compares the cursor against `created_at`, so edited articles can repeat or be skipped across pages |

Article queries fetch `limit + 1` rows to compute `hasNextPage`/`hasPreviousPage`, and results are reversed when paging backwards. The comment cursor query (`CommentReadService.findByArticleIdWithCursor`) has no SQL `LIMIT`, so comment pages can be larger than requested (see Known issues).

## Tests

`src/test/java` has 68 tests: REST controller tests (`io.spring.api`, MockMvc with mocked services), query service tests (`io.spring.application`, against in-memory SQLite), repository tests (`io.spring.infrastructure`) and domain/JWT unit tests (`io.spring.core`, `infrastructure/service`). There are no GraphQL tests.

## Known issues

These are documented here because they affect how the code behaves today. They have not been fixed.

- `POST /articles` without `tagList` returns 500 (`new HashSet<>(null)` in the `Article` constructor). GraphQL `createArticle` defaults the list to empty and is not affected.
- Changing an article's title to one whose slug already exists returns 500 (unique constraint) instead of a 422 validation error. `DuplicatedArticleConstraint` only applies to `NewArticleParam`.
- Deleting an article leaves its comments, tag links and favorites in the database.
- GraphQL `feed` throws `NullPointerException` for anonymous requests, and `me` throws when no `Authorization` header is sent; neither returns a proper authentication error.
- Updating a user's password (REST `PUT /user` or GraphQL `updateUser`) stores the raw value without BCrypt hashing, so that user can no longer log in.
- Article cursors use `updatedAt`, but article cursor queries filter and sort on `created_at`.
- Feed queries (`findArticlesOfAuthors` for REST `GET /articles/feed`, `findArticlesOfAuthorsWithCursor` for GraphQL `feed`/`Profile.feed`) apply `LIMIT` to rows joined with tags, so an article with several tags uses several rows. With two 3-tag articles, `limit=2` / `first: 2` returns 1 article and GraphQL reports `hasNextPage: false`.
- GraphQL `updateUser` does not validate the email format (see Application layer).
- GraphQL `createUser` throws `NullPointerException` (`INTERNAL`) when `input` is omitted; the schema declares it nullable.
- GraphQL `Article.comments` pages ignore the requested size beyond one row: no SQL `LIMIT`, and the pager removes only one extra row, so it returns too many comments and skips one.
- Selecting GraphQL `Comment.article` fails with a `ClassCastException` (the local context is a map, not `CommentData`).
- GraphQL "not found" and "forbidden" cases (`ResourceNotFoundException`, `NoAuthorizationException`) surface as `INTERNAL` errors.
