# ![RealWorld Example App using Java and Spring Boot](example-logo.png)

> ### Spring Boot + MyBatis codebase containing real world examples (CRUD, auth, advanced patterns, etc.) that adheres to the [RealWorld](https://github.com/gothinkster/realworld) spec and API.

This codebase demonstrates a fully fledged backend built with Spring Boot and MyBatis, including CRUD operations, JWT authentication, pagination, and more. It exposes the same domain through **both a REST API and a GraphQL API**.

For more information on how this works with other frontends/backends, head over to the [RealWorld](https://github.com/gothinkster/realworld) repo.

## Tech stack

Versions are taken from [`build.gradle`](build.gradle) and [`gradle-wrapper.properties`](gradle/wrapper/gradle-wrapper.properties).

| Component | Version |
| --- | --- |
| Java (source/target) | 11 |
| Gradle (wrapper) | 7.4 |
| Spring Boot (Web, Validation, Security) | 2.6.3 |
| MyBatis Spring Boot Starter | 2.2.2 |
| Netflix DGS (GraphQL) starter / codegen plugin | 4.9.21 / 5.0.6 |
| Flyway | managed by Spring Boot |
| SQLite JDBC | 3.36.0.3 |
| JJWT | 0.11.2 |
| Joda-Time | 2.10.13 |
| Lombok | managed by Spring Boot |
| Spotless (google-java-format) | 6.2.1 |
| REST Assured (tests) | 4.5.1 |

## Getting started

### Prerequisites

A JDK between **11 and 17**. The project targets Java 11, and the bundled Gradle 7.4 wrapper cannot run on JDK 18+ (it fails with `Unsupported class file major version`). If your default JDK is newer, point `JAVA_HOME` at a JDK 11 or 17 install before running `./gradlew`. Use **JDK 11** for `./gradlew build` and the Spotless tasks: the default `googleJavaFormat()` step that Spotless 6.2.1 uses needs internal `javac` packages that JDK 16+ does not export, so `spotlessJavaCheck` can fail on JDK 17.

### Run the application

    ./gradlew bootRun

The server listens on port 8080 on all network interfaces (the Spring Boot default), so it is reachable from other hosts unless a firewall blocks it. Set `server.address=127.0.0.1` to bind it to loopback only. Locally it is at http://localhost:8080. To check that it works:

    curl http://localhost:8080/tags

On first start Flyway creates the schema from [`V1__create_tables.sql`](src/main/resources/db/migration/V1__create_tables.sql) in a local SQLite file, `dev.db`, in the working directory. `./gradlew clean` deletes `dev.db`.

### Build and test

    ./gradlew build        # compile, generate GraphQL types, run tests, package the jar
    ./gradlew test         # run the test suite only

Database-backed tests (`DbTestBase` subclasses and `ArticleRepositoryTransactionTest`) use the `test` profile ([`application-test.properties`](src/main/resources/application-test.properties)), which switches to an in-memory SQLite database. Controller tests use `@WebMvcTest` with mocked services, and `ArticleTest` and `DefaultJwtServiceTest` are plain unit tests. `RealworldApplicationTests` does not activate that profile, so it starts against the default `dev.db` file and Flyway may create or migrate it.

### Code format

Formatting is enforced with Spotless and google-java-format:

    ./gradlew spotlessJavaApply   # reformat
    ./gradlew spotlessJavaCheck   # verify (also runs as part of `./gradlew build`)

### Docker

You'll need Docker installed. Spring Boot's buildpack support builds the image:

    ./gradlew bootBuildImage --imageName spring-boot-realworld-example-app
    docker run -p 8081:8080 spring-boot-realworld-example-app

The API is then available at http://localhost:8081.

### Using a RealWorld frontend

The API is served from the root, http://localhost:8080, **not** http://localhost:8080/api as some frontend documentation suggests. CORS allows any origin with the `Authorization`, `Cache-Control` and `Content-Type` headers, but does not allow credentials (`setAllowCredentials(false)`). Send the token in the `Authorization` header and do not use `credentials: "include"`, or the browser will block the response.

## API overview

See [docs/API.md](docs/API.md) for the full endpoint and schema reference.

### REST

Requests and responses follow the [RealWorld API spec](https://realworld-docs.netlify.app/specifications/backend/endpoints/) and are wrapped in a root key (`{"user": {...}}`, `{"article": {...}}`). Article lists and the feed return `{"articles": [...], "articlesCount": n}`, with both keys at the top level. Authenticate with the header `Authorization: Token <jwt>`.

| Method | Path | Auth |
| --- | --- | --- |
| POST | `/users` | No |
| POST | `/users/login` | No |
| GET, PUT | `/user` | Yes |
| GET | `/profiles/{username}` | Optional |
| POST, DELETE | `/profiles/{username}/follow` | Yes |
| GET | `/articles` (`tag`, `author`, `favorited`, `offset`, `limit`) | Optional |
| GET | `/articles/feed` (`offset`, `limit`) | Yes |
| POST | `/articles` | Yes |
| GET | `/articles/{slug}` | Optional |
| PUT, DELETE | `/articles/{slug}` | Yes (author only) |
| POST, DELETE | `/articles/{slug}/favorite` | Yes |
| GET | `/articles/{slug}/comments` | Optional |
| POST | `/articles/{slug}/comments` | Yes |
| DELETE | `/articles/{slug}/comments/{id}` | Yes (comment or article author) |
| GET | `/tags` | No |

### GraphQL

The GraphQL API is implemented with the [Netflix DGS framework](https://github.com/Netflix/dgs-framework). The schema is [`src/main/resources/schema/schema.graphqls`](src/main/resources/schema/schema.graphqls); the DGS codegen plugin generates the Java model types into `io.spring.graphql.types` and the `DgsConstants` class into `io.spring.graphql` (under `build/generated`) at build time.

- Endpoint: `POST http://localhost:8080/graphql`
- GraphiQL IDE: http://localhost:8080/graphiql. **Currently renders a blank page:** the page bundled with DGS 4.9.21 loads unversioned `react`/`react-dom` UMD scripts from unpkg, and current React releases no longer publish UMD builds. Use another GraphQL client (Postman, Insomnia, curl) against `/graphql` instead.
- Auth: the same `Authorization: Token <jwt>` header as REST. Get a token from the `createUser` or `login` mutation.
- Queries: `article`, `articles`, `feed`, `me`, `profile`, `tags`
- Mutations: `createUser`, `login`, `updateUser`, `followUser`, `unfollowUser`, `createArticle`, `updateArticle`, `favoriteArticle`, `unfavoriteArticle`, `deleteArticle`, `addComment`, `deleteComment`
- Connection fields (`articles`, `feed`, `Article.comments`, `Profile.articles`, `Profile.favorites`, `Profile.feed`) use Relay-style cursor pagination (`first`/`after` or `last`/`before`); one of `first` or `last` is required, and `first` wins if both are passed. Plain lists such as `tags` and `Article.tagList` take no pagination arguments.

A visualization of the schema:

![GraphQL schema](graphql-schema.png)

## How it works

The application follows some Domain-Driven Design ideas: REST and GraphQL are just two adapters over the same domain and application layers.

* Domain-Driven Design separates business terms from infrastructure terms.
* MyBatis implements the [Data Mapper](https://martinfowler.com/eaaCatalog/dataMapper.html) pattern for persistence.
* A [CQRS](https://martinfowler.com/bliki/CQRS.html)-style split separates the write model (domain entities and repositories) from the read model (query services that return DTOs).

### Project structure

```
src/main/java/io/spring
├── RealWorldApplication.java   Spring Boot entry point
├── JacksonCustomizations.java  Joda DateTime -> ISO-8601 (UTC) JSON serializer
├── MyBatisConfig.java          enables transaction management
├── api/                        REST controllers (Spring MVC)
│   ├── exception/              error types and @RestControllerAdvice handler
│   └── security/               Spring Security config and JwtTokenFilter
├── graphql/                    DGS data fetchers and mutations
│   └── exception/              GraphQL exception handler
├── application/                read side: query services, DTOs, pagination
│   ├── article/                ArticleCommandService and article params/validators
│   ├── data/                   read-model DTOs (ArticleData, ProfileData, ...)
│   └── user/                   UserService and user params/validators
├── core/                       domain model: entities, repository interfaces, domain services
│   ├── article/  comment/  favorite/  user/
│   └── service/                AuthorizationService, JwtService interface
└── infrastructure/             technical implementations
    ├── mybatis/mapper/         write-side MyBatis mappers
    ├── mybatis/readservice/    read-side MyBatis query interfaces
    ├── repository/             MyBatis implementations of the core repositories
    └── service/                DefaultJwtService (JJWT, HMAC; HS512 with a 64+ byte key)

src/main/resources
├── application.properties      runtime config (datasource, JWT, MyBatis, default avatar)
├── application-test.properties test profile (in-memory SQLite)
├── db/migration/               Flyway migrations
├── mapper/                     MyBatis XML mappings
└── schema/schema.graphqls      GraphQL schema
```

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for how a request flows through these layers.

## Configuration

Key properties in [`application.properties`](src/main/resources/application.properties):

| Property | Purpose |
| --- | --- |
| `spring.datasource.url` | Database URL (default `jdbc:sqlite:dev.db`) |
| `jwt.secret` | HMAC key used to sign JWTs. Use at least 64 bytes: `DefaultJwtService` builds an HS512 key, but `signWith(key)` lets JJWT pick the algorithm from the key length, so a shorter key signs with HS384/HS256 or (under 32 bytes) fails to issue tokens |
| `jwt.sessionTime` | Token lifetime in seconds (default `86400`, 24 hours) |
| `image.default` | Avatar URL assigned to newly registered users |

Any of these can be overridden with standard Spring Boot mechanisms. Prefer environment variables for secrets, loaded without typing the value into the shell (which would record it in shell history). For example, use `export JWT_SECRET="$(cat /path/to/jwt-secret)"`, or a secrets manager or orchestrator that injects `JWT_SECRET`, then run `./gradlew bootRun`. Avoid passing `--jwt.secret=...` on the command line, because process arguments are visible to other users on the host. The `jwt.secret` committed in the repository is for local development only; always override it in any shared or deployed environment.

## Database

The app uses a SQLite file database (`dev.db`) so local data survives restarts. Switching to another database means changing the `spring.datasource.*` properties, adding the matching JDBC driver, and checking the MyBatis XML for SQLite-specific SQL (for example `limit #{offset}, #{limit}`).

## Continuous integration

[`.github/workflows/sonarqube.yml`](.github/workflows/sonarqube.yml) runs a SonarQube scan and quality gate on pushes to `master` and on pull requests when the `SONAR_TOKEN` and `SONAR_HOST_URL` secrets are configured. There is no separate build/test workflow; run `./gradlew build` locally before opening a PR.

## Help

Please fork and PR to improve the project.
