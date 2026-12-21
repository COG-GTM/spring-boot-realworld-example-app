# Architecture

The code is split into layers inspired by Domain-Driven Design, with a CQRS-style separation between writes and reads. REST controllers and GraphQL resolvers are two thin adapters over the same application and domain code.

```
           REST (io.spring.api)        GraphQL (io.spring.graphql)
                     \                    /
                      v                  v
   write side: core repositories +    read side: application query services
   application command services       (ArticleQueryService, ...)
   (ArticleCommandService, UserService)          |
                     |                           v
                     v                 infrastructure/mybatis/readservice
   infrastructure/repository                     |   (ArticleReadService.xml,
                     |                           |    CommentReadService.xml, ...)
                     v                           |
   infrastructure/mybatis/mapper                 |
   (ArticleMapper.xml, UserMapper.xml, ...)      |
                      \                         /
                       v                       v
                  MyBatis XML (resources/mapper) -> SQLite
```

## Layers

**`core`**: the domain model. Entities (`Article`, `Tag`, `Comment`, `User`, `FollowRelation`, `ArticleFavorite`) and repository interfaces (`ArticleRepository`, `CommentRepository`, `UserRepository`, `ArticleFavoriteRepository`). `core/service` holds `AuthorizationService` (who may edit an article or comment) and the `JwtService` interface. This layer depends on Joda-Time and Lombok, plus Spring stereotype annotations on `UserRepository` (`@Repository`) and `JwtService` (`@Service`).

**`application`**: use cases.
- Writes: `article/ArticleCommandService` and `user/UserService` validate input (`@Validated` with custom constraints such as `DuplicatedArticleConstraint`, `DuplicatedEmailConstraint`, `DuplicatedUsernameConstraint` and `UpdateUserConstraint`) and call the core repositories. Simple writes such as follow, favorite and comment go straight from the adapter to the repository.
- Reads: `ArticleQueryService`, `CommentQueryService`, `ProfileQueryService`, `UserQueryService` and `TagsQueryService` return DTOs from `application/data` (`ArticleData`, `CommentData`, `ProfileData`, `UserData`) and add viewer-specific fields such as `favorited` and `following`.
- Pagination: `Page` (offset/limit, used by REST) and `CursorPageParameter`/`CursorPager` (cursor, used by GraphQL).

**`infrastructure`**: technical implementations.
- `repository/MyBatis*Repository` implement the core repository interfaces using the write-side mappers in `mybatis/mapper`.
- `mybatis/readservice` interfaces back the query services and map SQL rows directly to DTOs.
- `mybatis/DateTimeHandler` maps Joda `DateTime` to and from SQL timestamps.
- `service/DefaultJwtService` creates and parses tokens with JJWT.

**`api`** (REST) and **`graphql`**: adapters. They resolve the current user (`@AuthenticationPrincipal` for REST, `SecurityUtil.getCurrentUser()` for GraphQL), call application or core services, and shape the response.

## Request flow example: `POST /articles`

1. `JwtTokenFilter` authenticates the request and puts the `User` in the security context.
2. `ArticlesApi.createArticle` deserializes `{"article": {...}}` into `NewArticleParam` (`spring.jackson.deserialization.UNWRAP_ROOT_VALUE=true` plus `@JsonRootName`).
3. `ArticleCommandService.createArticle` validates the param, builds an `Article` (UUID id, slug from title) and calls `ArticleRepository.save`.
4. `MyBatisArticleRepository` inserts the article and its tags, reusing existing tags by name.
5. The controller reloads the article through `ArticleQueryService.findById`, which reads `ArticleData` and fills in favorite count and follow state.

## Persistence

- Schema: [`V1__create_tables.sql`](../src/main/resources/db/migration/V1__create_tables.sql), applied by Flyway at startup. Tables: `users`, `articles`, `article_favorites`, `follows`, `tags`, `article_tags`, `comments`. All ids are UUID strings.
- SQL: MyBatis XML files in [`src/main/resources/mapper`](../src/main/resources/mapper). `TransferData.xml` holds the shared result maps for read DTOs.
- MyBatis settings (`application.properties`): `map-underscore-to-camel-case`, `cache-enabled=true` (which only permits the second-level cache; no mapper declares `<cache/>`, so query results are not cached across sessions), a `default-statement-timeout` of 3000 (MyBatis reads this in seconds, so it is 50 minutes), and type handlers from `io.spring.infrastructure.mybatis`.

## Testing

Tests are in `src/test/java` and run with JUnit 5 (`./gradlew test`):

- `api/*ApiTest`: `@WebMvcTest` controller tests with REST Assured MockMvc and mocked services.
- `infrastructure/**`: `@MybatisTest` repository tests extending `DbTestBase` (in-memory SQLite, `test` profile). `ArticleRepositoryTransactionTest` instead loads the full context with `@SpringBootTest` on the `test` profile.
- `application/**`: query service tests that extend `DbTestBase` and use the real MyBatis read services.
- `core/article/ArticleTest`: slug generation unit tests.
- `infrastructure/service/DefaultJwtServiceTest`: plain JUnit token round-trip tests (no Spring context).
- `RealworldApplicationTests`: full `@SpringBootTest` context-load check.

There are no automated tests for the GraphQL resolvers.
