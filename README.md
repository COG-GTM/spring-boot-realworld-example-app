# ![RealWorld Example App using Java and Spring Boot](example-logo.png)

[![Java CI](https://github.com/ankehao-demo/spring-boot-realworld-example-app/actions/workflows/gradle.yml/badge.svg)](https://github.com/ankehao-demo/spring-boot-realworld-example-app/actions/workflows/gradle.yml)

> ### Spring Boot + MyBatis codebase containing real world examples (CRUD, auth, advanced patterns, etc.) that adheres to the [RealWorld](https://github.com/gothinkster/realworld) spec and API.

This repository is a backend for "Conduit", the RealWorld social blogging app. It exposes the same domain over **two APIs at once**:

- a **REST API** that follows the RealWorld API spec, and
- a **GraphQL API** built with Netflix [DGS](https://github.com/Netflix/dgs-framework).

It also ships an optional **React + TypeScript frontend** in [`frontend/`](frontend/README.md) that talks to the REST API.

For how this works with other RealWorld frontends/backends, see the [RealWorld](https://github.com/gothinkster/realworld) project.

## Tech stack

Versions are taken from [`build.gradle`](build.gradle) and [`gradle-wrapper.properties`](gradle/wrapper/gradle-wrapper.properties).

| Area | Technology |
| --- | --- |
| Language / runtime | Java 11 (`sourceCompatibility = '11'`) |
| Build | Gradle 7.4 (wrapper) |
| Framework | Spring Boot 2.6.3 (Web, Validation, Security, HATEOAS starter) |
| GraphQL | Netflix DGS 4.9.21 + DGS codegen plugin 5.0.6 |
| Persistence | MyBatis Spring Boot Starter 2.2.2, SQLite (`sqlite-jdbc` 3.36.0.3) |
| Migrations | Flyway (version managed by Spring Boot) |
| Auth | Spring Security + JWT (`jjwt` 0.11.2, HS512) |
| Dates | Joda-Time 2.10.13 |
| Boilerplate | Lombok |
| Tests | JUnit 5, Spring Boot Test, REST Assured 4.5.1 (MockMvc), MyBatis test starter |
| Formatting | Spotless 6.2.1 with Google Java Format |
| CI | GitHub Actions ([`.github/workflows/gradle.yml`](.github/workflows/gradle.yml)) runs `./gradlew clean test` on JDK 11 |

## Getting started

### Prerequisites

- **JDK 11.** The build targets Java 11. Use a JDK 11 to run Gradle: with JDK 17 the `spotlessJavaCheck` / `build` tasks fail because the bundled google-java-format version cannot access JDK internals.
- No database server is needed. The app uses an SQLite file.

### Run the backend

```bash
./gradlew bootRun
```

The server starts on **http://localhost:8080**. Check that it works:

```bash
curl http://localhost:8080/tags
# {"tags":[]}
```

On startup Flyway applies [`V1__create_tables.sql`](src/main/resources/db/migration/V1__create_tables.sql) to `dev.db` in the current working directory. Data persists across restarts. Delete `dev.db` (or run `./gradlew clean`, which deletes `./dev.db`) to start fresh.

### Build and run a jar

```bash
./gradlew bootJar
JWT_SECRET=<your-own-long-random-key> java -jar build/libs/spring-boot-realworld-example-app-0.0.1-SNAPSHOT.jar
```

There is no `settings.gradle`, so the jar is named after the checkout directory (`build/libs/<directory-name>-0.0.1-SNAPSHOT.jar`). `./gradlew build` also produces a `-plain.jar` (no dependencies). Run the jar without the `-plain` suffix.

The server listens on all network interfaces on port 8080. Without `JWT_SECRET` it signs tokens with the committed development key, so anyone who knows that key and a user ID can forge a token for that user. Always set your own key outside a local machine, and add `--server.address=127.0.0.1` to keep it local.

### Run with Docker

You need Docker installed. Spring Boot's buildpack support builds the image:

```bash
./gradlew bootBuildImage --imageName spring-boot-realworld-example-app
docker run -p 8081:8080 spring-boot-realworld-example-app
```

The API is then available on http://localhost:8081. Pass `-e JWT_SECRET=...` to `docker run` to replace the development signing key. To point the frontend at it, start it with `VITE_API_BASE_URL=http://localhost:8081 npm run dev`.

### Run the frontend (optional)

```bash
cd frontend
npm install
npm run dev   # http://localhost:3000, calls the API at VITE_API_BASE_URL (default http://localhost:8080)
```

See [`frontend/README.md`](frontend/README.md) for details.

### Use another RealWorld frontend

The API root is http://localhost:8080, **not** http://localhost:8080/api as some RealWorld frontend docs suggest. CORS allows any origin.

## API overview

The full reference with request/response shapes is in [`docs/API.md`](docs/API.md).

### REST

Authenticated requests send `Authorization: Token <jwt>`. The JWT is returned by register, login and `GET /user`.

| Method | Path | Auth | Description |
| --- | --- | --- | --- |
| POST | `/users` | – | Register |
| POST | `/users/login` | – | Log in |
| GET | `/user` | required | Current user |
| PUT | `/user` | required | Update current user |
| GET | `/profiles/{username}` | optional | Get profile |
| POST | `/profiles/{username}/follow` | required | Follow user |
| DELETE | `/profiles/{username}/follow` | required | Unfollow user |
| GET | `/articles` | optional | List articles (`tag`, `author`, `favorited`, `offset`, `limit`) |
| GET | `/articles/feed` | required | Articles by followed users (`offset`, `limit`) |
| POST | `/articles` | required | Create article |
| GET | `/articles/{slug}` | optional | Get article |
| PUT | `/articles/{slug}` | required (author) | Update article |
| DELETE | `/articles/{slug}` | required (author) | Delete article |
| POST | `/articles/{slug}/favorite` | required | Favorite article |
| DELETE | `/articles/{slug}/favorite` | required | Unfavorite article |
| GET | `/articles/{slug}/comments` | optional | List comments |
| POST | `/articles/{slug}/comments` | required | Add comment |
| DELETE | `/articles/{slug}/comments/{id}` | required (comment or article author) | Delete comment |
| GET | `/tags` | – | List tags |

### GraphQL

- Endpoint: `POST http://localhost:8080/graphql`
- In-browser IDE: http://localhost:8080/graphiql
- Schema: [`src/main/resources/schema/schema.graphqls`](src/main/resources/schema/schema.graphqls)

Queries: `article`, `articles`, `feed`, `me`, `profile`, `tags`.
Mutations: `createUser`, `login`, `updateUser`, `followUser`, `unfollowUser`, `createArticle`, `updateArticle`, `favoriteArticle`, `unfavoriteArticle`, `deleteArticle`, `addComment`, `deleteComment`.

List fields (`articles`, `feed`, `Article.comments`, `Profile.articles/favorites/feed`) use Relay-style cursor pagination: pass `first` (+ optional `after`) or `last` (+ optional `before`). One of `first`/`last` is required.

```bash
curl -s http://localhost:8080/graphql \
  -H 'Content-Type: application/json' \
  -d '{"query":"{ tags articles(first: 5) { edges { node { slug title } } pageInfo { hasNextPage endCursor } } }"}'
```

The schema visualized:

![GraphQL schema](graphql-schema.png)

## How it works

The code follows Domain-Driven Design ideas: REST and GraphQL are two adapters over the same domain and application layers. Persistence uses MyBatis ([Data Mapper](https://martinfowler.com/eaaCatalog/dataMapper.html)), and reads are separated from writes ([CQRS](https://martinfowler.com/bliki/CQRS.html)-style). See [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for details.

### Project structure

```
src/main/java/io/spring
├── RealWorldApplication.java   # Spring Boot entry point
├── JacksonCustomizations.java  # Joda DateTime -> ISO-8601 UTC JSON
├── MyBatisConfig.java          # enables transaction management
├── api/                        # REST controllers (Spring MVC)
│   ├── exception/              # error types + @RestControllerAdvice (422/401/403/404)
│   └── security/               # WebSecurityConfig, JwtTokenFilter, CORS
├── graphql/                    # DGS data fetchers and mutations
│   └── exception/              # GraphQL error mapping
├── application/                # query services, cursor paging, DTOs (data/)
│   ├── article/                # ArticleCommandService + params/validators
│   └── user/                   # UserService + params/validators
├── core/                       # domain entities, repository interfaces, domain services
│   ├── article/  comment/  favorite/  user/
│   └── service/                # AuthorizationService, JwtService interface
└── infrastructure/
    ├── mybatis/mapper/         # write-side MyBatis mappers
    ├── mybatis/readservice/    # read-side MyBatis query interfaces
    ├── repository/             # MyBatis implementations of core repositories
    └── service/                # DefaultJwtService

src/main/resources
├── application.properties      # datasource, JWT, MyBatis settings
├── application-test.properties # in-memory SQLite for tests
├── db/migration/               # Flyway migrations
├── mapper/                     # MyBatis XML mappers
└── schema/schema.graphqls      # GraphQL schema (input to DGS codegen)

frontend/                       # optional React + Vite + Tailwind client
```

GraphQL types and constants (`io.spring.graphql.types.*`, `io.spring.graphql.DgsConstants`) are generated from the schema into `build/generated` by the `generateJava` task, which runs automatically before `compileJava`.

## Configuration

Settings live in [`src/main/resources/application.properties`](src/main/resources/application.properties). Any of them can be overridden with Spring Boot's usual mechanisms (environment variables, `--key=value` arguments).

| Property | Purpose |
| --- | --- |
| `spring.datasource.url` | `jdbc:sqlite:dev.db` (tests with the `test` profile use `jdbc:sqlite::memory:`) |
| `jwt.secret` | HS512 signing key. The committed value is a development default: override it in any shared deployment, e.g. `JWT_SECRET=... ./gradlew bootRun`. |
| `jwt.sessionTime` | Token lifetime in seconds (default `86400`, 24 h) |
| `image.default` | Avatar URL given to newly registered users |
| `mybatis.*` | Mapper locations, type handlers, underscore-to-camel-case mapping |

## Tests

```bash
./gradlew test
```

The suite (68 tests) covers the REST controllers with MockMvc/REST Assured, the query services, the MyBatis repositories against in-memory SQLite, and the domain model. There are no automated GraphQL tests. Repository tests run with `@ActiveProfiles("test")` (in-memory SQLite), but `RealworldApplicationTests` uses the default profile, so `./gradlew test` creates or opens `dev.db` in the working directory.

## Code format

The build uses Spotless with Google Java Format.

```bash
./gradlew spotlessJavaApply   # format
./gradlew spotlessJavaCheck   # verify (part of ./gradlew build)
```

## Help

Please fork and open a PR to improve the project.
