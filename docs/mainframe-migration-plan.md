# Mainframe Migration Plan: CICS + JCL/COBOL Batch to Spring Boot

| | |
|---|---|
| **Status** | Draft for review |
| **Scope** | CICS online transactions, JCL/COBOL batch jobs, DB2 and VSAM data |
| **Target platform** | This repository (`io.spring` Spring Boot application) |
| **Approach** | Incremental strangler-fig cutover with parallel-run reconciliation |

## Contents

0. [Context and target platform baseline](#0-context-and-target-platform-baseline)
1. [Assessment and inventory](#1-assessment-and-inventory)
2. [Target architecture mapping](#2-target-architecture-mapping)
3. [Data migration strategy](#3-data-migration-strategy)
4. [Strangler-pattern incremental cutover](#4-strangler-pattern-incremental-cutover)
5. [Batch conversion guidance](#5-batch-conversion-guidance)
6. [Testing strategy](#6-testing-strategy)
7. [Decommission criteria](#7-decommission-criteria)
8. [Appendix: worked example](#appendix-a-worked-example-account-domain)

---

## 0. Context and target platform baseline

The mainframe workload has two halves:

- **Online:** CICS transactions (3270/BMS screens and/or COMMAREA/channel-based
  programs called from other systems) that read and update DB2 tables and VSAM files.
- **Batch:** JCL jobs, run by an enterprise scheduler (CA-7, Control-M, TWS/IWS),
  that execute COBOL programs, DFSORT/ICETOOL steps and IDCAMS utilities against
  sequential files, GDGs, VSAM clusters and DB2.

The target is this Spring Boot codebase. Its existing layering is the template every
migrated function must follow:

| Package | Role today | Role for migrated workload |
|---|---|---|
| `io.spring.api` | Spring MVC REST controllers (`ArticlesApi`, `UsersApi`, ...), `security/` (JWT filter, `WebSecurityConfig`), `exception/` (`CustomizeExceptionHandler`) | REST endpoints replacing CICS transactions |
| `io.spring.graphql` | DGS datafetchers/mutations, a second adapter over the same services | Optional: GraphQL facade for screens that aggregate many inquiries |
| `io.spring.application` | CQRS: `*QueryService` (read), `article/ArticleCommandService`, `user/UserService` (write), `*Param` input objects with Bean Validation, `data/*Data` DTOs | Business orchestration ported from COBOL `PROCEDURE DIVISION` logic; COMMAREA/BMS fields become `*Param` and `*Data` classes |
| `io.spring.core` | Domain entities (`Article`, `User`, `Comment`) and repository interfaces (`ArticleRepository`, `UserRepository`) | Domain entities derived from copybooks/DCLGENs; repository interfaces replacing `EXEC CICS READ/WRITE` and `EXEC SQL` |
| `io.spring.infrastructure` | MyBatis mappers (`mybatis/mapper`), read services (`mybatis/readservice`), repository implementations (`repository/MyBatis*Repository`), type handlers (`mybatis/DateTimeHandler`) | Persistence for migrated DB2/VSAM data; EBCDIC/copybook codecs; CDC consumers |
| `src/main/resources/mapper/*.xml` | MyBatis SQL | Ported DB2 embedded SQL |
| `src/main/resources/db/migration` | Flyway (`V1__create_tables.sql`) | DDL for migrated DB2 tables and VSAM-derived tables, Spring Batch metadata tables |
| *(new)* `io.spring.batch` | — | Spring Batch job definitions: a third adapter next to `api` and `graphql`, calling `application`/`core` |

### Platform gaps to close before migration (Phase 0)

The codebase is a good structural template, but it is not yet a mainframe-replacement
runtime. These items are prerequisites, tracked as Phase 0 work in §4:

| Gap | Current state | Required change |
|---|---|---|
| Production database | SQLite (`spring.datasource.url=jdbc:sqlite:dev.db`) | Server RDBMS (PostgreSQL, or Db2 LUW to minimise SQL dialect changes). Decision required. Existing SQL is SQLite dialect and must be ported with it: `V1__create_tables.sql` uses `text` columns (no such type on Db2; use `CLOB`/`VARCHAR`), and `ArticleReadService.xml` uses `limit #{page.offset}, #{page.limit}`, which PostgreSQL and Db2 reject (`LIMIT ... OFFSET ...` / `OFFSET ... FETCH FIRST`). Run the full test suite against the chosen engine, and migrate every existing `V1__create_tables.sql` table (users, articles, article_tags, tags, follows, article_favorites, comments), which the mainframe bulk load does not include, under a brief write freeze with a final row-count check, SQLite does not enforce `varchar(255)`, so measure the longest existing values (e.g. `articles.title`, which `NewArticleParam` does not limit) and widen those columns on the target before the copy; convert `created_at`/`updated_at`, which default `sqlite-jdbc` settings store as epoch-millisecond integers (rows filled by the `CURRENT_TIMESTAMP` default hold text), to UTC timestamps; then switch `spring.datasource.url` **and** `spring.datasource.driver-class-name` (currently `org.sqlite.JDBC`), after adding the chosen JDBC driver to `build.gradle` (only `org.xerial:sqlite-jdbc` is there today). |
| Persistence style | MyBatis only; JPA is **not** a dependency today | Keep MyBatis as the default: it maps 1:1 to COBOL embedded SQL and keeps hand-tuned DB2 SQL reviewable. Add `spring-boot-starter-data-jpa` only for simple CRUD aggregates if a team prefers it, and never mix both for the same table. |
| Batch runtime | No Spring Batch | Add `spring-boot-starter-batch` (Spring Batch 4.3 on Boot 2.6) and `spring-batch-test`; Flyway migration for `BATCH_*` metadata tables. Set `spring.batch.job.enabled=false` by default so web startup does not run every registered job; enable it only in the `batch` profile (§5.7). |
| Scheduling | None | Enterprise scheduler integration and/or `@Scheduled` + distributed lock (§5.7). |
| Decimal arithmetic | No monetary types | `BigDecimal` with explicit scale and `RoundingMode` matching COBOL `ROUNDED`/truncation rules. |
| Authorization | JWT authentication, `AuthorizationService` for ownership checks; `JwtTokenFilter` builds the authentication with `Collections.emptyList()` authorities | Map RACF/ACF2/Top Secret transaction and resource profiles to roles (e.g. a user-role table), and change `JwtTokenFilter` to load them into the token, or every role check fails. Before migrated APIs go live, move `jwt.secret` out of `application.properties` into a secrets manager and rotate it (or verify tokens from the enterprise IdP with its public key, moving login in `UsersApi` and `MeDatafetcher` to the IdP at the same time, since both still issue tokens through `DefaultJwtService`, and mapping the IdP subject to the local user, e.g. an `idp_subject` column `JwtTokenFilter` looks up, since it treats `sub` as the local user ID), since anyone with the checked-in key can mint a token for any user. Inject it as an environment variable, with a non-production key in the local and `test` profiles so `bootRun` and `RealworldApplicationTests` still start, and update the README's `./gradlew bootRun` and `docker run` commands to activate that profile or pass the variable; retire the checked-in key immediately (every user signs in again), since it is public; for later routine rotations of an uncompromised key, `DefaultJwtService` may accept the previous key for one token lifetime. |
| Observability | Default logging | Correlation IDs (replacing CICS task numbers), metrics per endpoint/job, audit log replacing SMF/journal records. |

---

## 1. Assessment and inventory

Goal: a complete, machine-readable inventory (CSV/JSON in source control) that every
later phase references. Nothing is migrated that is not in the inventory, and nothing
in the inventory is left without a disposition (`migrate`, `replace`, `retire`).

### 1.1 COBOL programs

- [ ] List every load module and its source member (PDS/Endevor/ChangeMan); flag
      load modules with **no matching source** (needs decompile or rewrite from spec).
- [ ] Classify each program: CICS online, batch, called subroutine, DB2 stored procedure, utility.
- [ ] Record compiler options that change behaviour: `TRUNC(STD|OPT|BIN)`, `ARITH(EXTEND)`,
      `NUMPROC`, `DATA(24|31)`, codepage (`CODEPAGE(1140)`).
- [ ] Build the static call graph: `CALL` (static and dynamic, including `CALL WS-PGM-NAME`),
      `EXEC CICS LINK/XCTL`, `EXEC CICS START`.
- [ ] Copybook usage matrix: program × copybook, distinguishing record layouts,
      COMMAREA layouts, DCLGENs and working-storage constants.
- [ ] Data access per program: files (`SELECT ... ASSIGN`), DB2 tables (static SQL and `PREPARE`),
      VSAM files via CICS (`EXEC CICS READ FILE(...)`), TS/TD queues.
- [ ] Complexity and risk metrics: LOC, cyclomatic complexity, `GO TO`/`ALTER` usage,
      `REDEFINES` count, `OCCURS DEPENDING ON`, packed-decimal arithmetic density.
- [ ] Dead code: programs not referenced by any JCL, CSD entry or caller, and not executed
      in the last N months of SMF type 30/110 records.
- [ ] Business owner and SME per program.

### 1.2 JCL and scheduling

- [ ] Export all production JCL, PROCs, `INCLUDE` members and symbolic overrides.
- [ ] Export the scheduler database: job, predecessors/successors, calendars, time windows,
      resources, triggers (dataset triggers, file arrival).
- [ ] Per job step: `PGM=`, `PARM=`, `COND=` / `IF-THEN-ELSE`, `RESTART=` usage, region,
      return-code conventions.
- [ ] Per DD: dataset name, `DISP`, GDG relative generation (`(0)`, `(+1)`, `(-1)`),
      `DCB` (RECFM, LRECL, BLKSIZE), SYSOUT classes and report distribution.
- [ ] Utility steps: DFSORT/SYNCSORT control cards, IDCAMS (`REPRO`, `DEFINE`, `DELETE`,
      `VERIFY`), IEBGENER, IEFBR14, FTP/Connect:Direct transmissions.
- [ ] Checkpoint/restart behaviour: programs that issue checkpoints, commit frequency,
      restart instructions in operator run books.
- [ ] Batch window SLAs, historical run times (SMF 30), peak volumes, month/quarter/year-end variants.
- [ ] External interfaces: inbound and outbound files, their counterparties and formats.

### 1.3 CICS transactions

- [ ] Export the CSD: `TRANSACTION`, `PROGRAM`, `MAPSET`, `FILE`, `TDQUEUE`, `TSMODEL`,
      `URIMAP`/`WEBSERVICE`, `DB2ENTRY`.
- [ ] Per transaction: TRANID, initial program, mapset/map, invocation path (3270 terminal,
      `EXEC CICS START`, MQ trigger, CICS web services, ECI/IPIC from distributed callers).
- [ ] Conversation model: pseudo-conversational (`RETURN TRANSID COMMAREA`) vs conversational;
      COMMAREA/channel-container layouts and sizes.
- [ ] Classify each transaction as **inquiry** (read-only) or **update**; this drives the
      CQRS split in §2 and cutover order in §4.
- [ ] Unit-of-work boundaries: `SYNCPOINT`, `SYNCPOINT ROLLBACK`, `READ UPDATE`/`REWRITE`
      pairs, `ENQ`/`DEQ`.
- [ ] Error handling: `HANDLE CONDITION`, `RESP`/`RESP2` checks, `HANDLE ABEND`, abend codes.
- [ ] Security: RACF transaction profiles, resource-level security, user-to-group mappings.
- [ ] Volumes and latency: CICS monitoring (SMF 110) transactions per second, p95 response time.

### 1.4 DB2 and VSAM datasets

- [ ] DB2: DDL for all tables, views, indexes, RI constraints, triggers, stored procedures,
      sequences/identity columns, table sizes and growth.
- [ ] DB2 column types needing care: `DECIMAL(p,s)`, `DATE`/`TIME`/`TIMESTAMP`, `CHAR` with
      trailing spaces, `GRAPHIC`/`VARGRAPHIC` (DBCS), `FOR BIT DATA`.
- [ ] Packages and plans: static SQL per program, isolation levels (`CS`, `RR`, `UR`),
      lock escalation history.
- [ ] VSAM: `LISTCAT ALL` for every cluster: type (KSDS, ESDS, RRDS, LDS), key offset/length,
      record size (fixed/variable), alternate indexes (AIX) and paths, `SHAREOPTIONS`.
- [ ] Record layouts: link every dataset to its copybook(s); flag multi-record-type files
      (`REDEFINES` keyed by a record-type byte).
- [ ] Sequential files and GDGs: retention (generation limit), consumers per generation.
- [ ] Codepage per dataset (IBM-037, IBM-1140, IBM-500, IBM-273, ...) and any DBCS fields.
- [ ] Data quality profiling: invalid packed decimals, LOW-VALUES/HIGH-VALUES sentinels,
      non-printable bytes in text fields, invalid dates (`00000000`, `99999999`).
- [ ] Data classification: PII/PCI fields that need masking in lower environments.

### 1.5 Inventory outputs

| Artifact | Used by |
|---|---|
| `inventory/programs.csv` (program, type, LOC, callers, callees, copybooks, data access, disposition) | §2 mapping, §4 wave planning |
| `inventory/transactions.csv` (TRANID, program, inquiry/update, volume, p95, callers) | §2.1, §4 |
| `inventory/jobs.csv` + scheduler dependency graph | §5, §4 batch waves |
| `inventory/datasets.csv` (DSN, type, copybook, codepage, size, owner program) | §3 |
| Copybook-to-table mapping document | §2.3, §3.2 |

---

## 2. Target architecture mapping

### 2.1 CICS transactions to Spring MVC REST endpoints

Each CICS transaction becomes one or more REST operations on a controller in
`io.spring.api`, following the existing controller pattern: thin controller, `@Valid`
input object, a command service for updates and a query service for reads.

| CICS concept | Target in this codebase | Existing example |
|---|---|---|
| TRANID + initial program | A `@RestController` class in `io.spring.api` with a resource path | `ArticlesApi` (`@RequestMapping("/articles")`) |
| Inquiry transaction (e.g. `READ FILE`, `SELECT`) | `@GetMapping` calling an `application.*QueryService` | `ArticlesApi.getArticles` → `ArticleQueryService.findRecentArticles` |
| Update transaction (`WRITE`/`REWRITE`/`DELETE`, `INSERT`/`UPDATE`) | `@PostMapping`/`@PutMapping`/`@DeleteMapping` calling a command service | `ArticlesApi.createArticle` → `ArticleCommandService.createArticle` |
| COMMAREA / BMS input map fields | `*Param` class in `application/<domain>/` with Bean Validation annotations | `application/article/NewArticleParam` |
| BMS output map / COMMAREA output | `*Data` DTO in `application/data/` | `application/data/ArticleData` |
| Field edits in COBOL (`IF WS-AMOUNT NOT NUMERIC`) | `javax.validation` constraints and custom validators | `DuplicatedArticleConstraint` + `DuplicatedArticleValidator` |
| Screen error message line | `422` with field errors from `CustomizeExceptionHandler` | `FieldErrorResource`, `ErrorResource` |
| `RESP(NOTFND)` | `ResourceNotFoundException` → 404 (today with Spring Boot's default error body, not the `errors` envelope) | `api/exception/ResourceNotFoundException` |
| `RESP(NOTAUTH)` / RACF denial | `NoAuthorizationException` → 403 (today with Spring Boot's default error body); role checks | `api/exception/NoAuthorizationException`, `core/service/AuthorizationService` |
| `RESP(DUPREC)` / SQLCODE -803 | Validation constraint for the friendly message **and** an `@ExceptionHandler(DuplicateKeyException.class)` in the migration-scoped advice (§2.1 error contract) → 422, not in the global `CustomizeExceptionHandler`, where it would also change existing errors such as an article slug collision; because two concurrent requests can both pass the validator before the unique constraint rejects one | `DuplicatedEmailValidator` (pre-check only) |
| Sign-on / RACF user | JWT bearer token via `JwtTokenFilter`, rules in `WebSecurityConfig` | `api/security/*` |
| Pseudo-conversational state in COMMAREA | Stateless requests; state passed by the client or persisted explicitly | Stateless security (no `HttpSession`) |
| `STARTBR`/`READNEXT`/`READPREV` browse, PF7/PF8 paging | Cursor pagination keyed on the unique record key (the VSAM key, or `(timestamp, key)` for time-ordered lists), with `WHERE key > #{cursor} ORDER BY key` for `READNEXT`/PF8 and `WHERE key < #{cursor} ORDER BY key DESC` (results reversed) for `READPREV`/PF7 | `CursorPageParameter`, `CursorPager`; note `DateTimeCursor` uses the timestamp alone and skips rows that tie at a page boundary, so do not copy it for browses |
| `SYNCPOINT`, `READ UPDATE`+`REWRITE` | `@Transactional` on the command service or repository method, plus optimistic locking: a `version` column, `UPDATE ... SET ..., version = version + 1 WHERE id = #{id} AND version = #{version}` (check and bump in one statement), and a conflict error when 0 rows are updated | `MyBatisArticleRepository.save` shows `@Transactional` only; `ArticleMapper.update` matches on ID alone, so the version check must be added for migrated entities |
| `ENQ`/`DEQ` on a resource name | `SELECT ... FOR UPDATE` or a version-column check in the mapper SQL | — |
| `LINK` to a subprogram | Method call on an `application` or `core` service | `ArticleCommandService` using `ArticleRepository` |
| `START TRANSID` (async) | Spring `@Async`, a message queue, or a Spring Batch job launch | — |
| TS queue (scratchpad) | Within one task: a local object. Across a pseudo-conversation: a server-side store (table or cache with TTL) keyed by a conversation ID the client sends back, storing the owning user's ID and rejecting any other caller, since the app is stateless (no `HttpSession`); never in-memory shared state | — |
| TD queue (to batch/printer) | Outbox table read by a batch job, or a message topic | — |
| `ASKTIME`/`FORMATTIME` | Joda `DateTime` (already used) or `java.time` | `infrastructure/mybatis/DateTimeHandler` |
| Distributed callers (ECI/IPIC, CICS web services) | Same REST endpoint; versioned path or header | — |

Guidance:

- **One resource-oriented API per business entity, not one endpoint per TRANID.**
  Several TRANIDs often operate on the same entity (inquire, add, change, delete
  account); they collapse into one controller, e.g. `AccountsApi`.
- **Keep the CQRS split the repo already uses.** Inquiry transactions go to a
  `*QueryService` backed by a `infrastructure/mybatis/readservice/*ReadService`
  mapper returning `*Data` DTOs (see `ArticleReadService` + `ArticleReadService.xml`).
  Update transactions go to a command service that loads a `core` entity through a
  repository, calls behaviour on the entity (`Article.update(...)`), and saves it.
- **Business rules move to `core` entities and `application` services, not controllers.**
  `PROCEDURE DIVISION` paragraphs that compute or validate belong in entity methods
  or domain services in `core`; paragraphs that orchestrate (read A, read B, compute,
  write C) belong in an `application` command service.
- **3270 screens are replaced by a separate front end** that calls these endpoints;
  screen flow (PF keys, `XCTL` between programs) becomes front-end navigation.
  The GraphQL adapter (`io.spring.graphql`) can serve screens that combine several
  inquiries in one round trip.
- **Error contract:** CICS programs return status in COMMAREA fields; REST clients
  get an HTTP status. Today only validation failures (422) carry the
  `{"errors": {...}}` body from `CustomizeExceptionHandler`; `ResourceNotFoundException`
  and `NoAuthorizationException` only set a status, so the servlet error dispatch returns
  Spring Boot's default body (`timestamp`, `status`, `error`, `path`); `@WebMvcTest`
  tests do not run that dispatch, so contract tests for it need `@SpringBootTest(webEnvironment = RANDOM_PORT)` with a
  real HTTP request (a bare `@SpringBootTest` uses a mock servlet environment too). If callers need the COMMAREA
  return code or message, add migration-specific exceptions (or a
  `@RestControllerAdvice(assignableTypes = {AccountsApi.class, ...})` listing only the
  migrated controllers, ordered ahead of `CustomizeExceptionHandler`; not
  `basePackageClasses`, which would match every controller in `io.spring.api`) that return the same envelope; do not change the global handling of
  `ResourceNotFoundException`/`NoAuthorizationException`, which existing endpoints
  (`ArticleApi`, `CommentsApi`, `ProfileApi`, ...) rely on for their current bodies. Document the mapping per transaction in the API spec.

Example landing for a hypothetical account transaction set (see Appendix A):

```
src/main/java/io/spring/
├── api/
│   └── AccountsApi.java                 # ACIQ (inquire), ACUP (update), ACAD (add)
├── application/
│   ├── AccountQueryService.java         # inquiry path, returns AccountData
│   ├── account/
│   │   ├── AccountCommandService.java   # update path (COBOL 2000-UPDATE-ACCOUNT)
│   │   ├── UpdateAccountParam.java      # from ACUP COMMAREA / BMS map ACUPMAP
│   │   └── ValidAccountStatusValidator.java
│   └── data/
│       └── AccountData.java             # inquiry output (BMS map ACIQMAP)
├── core/
│   └── account/
│       ├── Account.java                 # from copybook ACCTREC / DCLGEN ACCOUNT
│       └── AccountRepository.java       # replaces EXEC CICS READ FILE('ACCTMST')
└── infrastructure/
    ├── mybatis/
    │   ├── mapper/AccountMapper.java
    │   └── readservice/AccountReadService.java
    └── repository/
        └── MyBatisAccountRepository.java
src/main/resources/
├── mapper/AccountMapper.xml             # ported EXEC SQL statements
├── mapper/AccountReadService.xml
└── db/migration/V3__create_account_tables.sql
```

### 2.2 Batch jobs to Spring Batch with a scheduler

| JCL / batch concept | Spring Batch / Spring equivalent |
|---|---|
| `JOB` | `Job` bean (`JobBuilderFactory`), one `@Configuration` class per job in `io.spring.batch.<jobname>` |
| `EXEC PGM=<COBOL>` step that processes records | Chunk-oriented `Step`: `ItemReader` → `ItemProcessor` → `ItemWriter` |
| `EXEC PGM=` step with no record loop (setup, control totals) | `Tasklet` step |
| `PARM=` / symbolic parameters | `JobParameters` (identifying for business date, non-identifying for options) |
| `DD DSN=...,DISP=SHR` input file | `FlatFileItemReader` / custom fixed-length reader using a copybook codec |
| `DD DSN=...(+1),DISP=(NEW,CATLG,DELETE)` output | `FlatFileItemWriter` to a staging path, promoted on step success (§5.5); for a `RECFM=FB` file a mainframe reader still uses, use a byte-oriented writer instead (an `ItemStreamWriter` writing each record's copybook-encoded `byte[]` of exactly LRECL bytes to the staging file, buffering the chunk's records and writing them in a `TransactionSynchronization.beforeCommit`, as `FlatFileItemWriter` does with `transactional(true)`, so a rolled-back chunk retry writes nothing (and truncating to the last committed offset in `afterCompletion` when the status is `STATUS_ROLLED_BACK`, in case the commit failed after `beforeCommit` wrote), and forcing it to disk (`FileChannel.force`) before the chunk commits, as `FlatFileItemWriter` does only with `forceSync(true)`, so a host crash cannot leave the saved offset past the file's end (with either writer, also fsync the staging directory once after creating the file, since `force` does not persist a new directory entry), and saving in the `ExecutionContext` the offset the file will have once that chunk is written (last committed offset + buffered records × LRECL), since `ItemStream.update` runs before `beforeCommit`, for restart truncation), since FB records have no delimiters and a text encoder would alter packed and binary fields |
| DB2 cursor in batch | `JdbcCursorItemReader` / `MyBatisCursorItemReader` (`mybatis-spring` batch support) |
| DB2 `INSERT`/`UPDATE` in batch | `MyBatisBatchItemWriter` reusing mapper statements from `infrastructure/mybatis/mapper`, only in steps whose processor makes no MyBatis calls: MyBatis cannot switch a transaction's session from the default `SIMPLE` executor (used by repositories such as `MyBatisArticleRepository`) to `BATCH`. Where the processor reads through repositories, write through the same repositories/mappers instead |
| VSAM KSDS random read inside the loop | Repository call from the `ItemProcessor` (`core` repository interface) |
| `COND=` / `IF (STEP1.RC > 4)` | Conditional flow: `.on("FAILED")`, `.on("COMPLETED_WITH_WARNINGS")`, `JobExecutionDecider` |
| Return code (`RETURN-CODE`, `RC=4`, `RC=8`, `RC=16`) | `ExitStatus` per step; process exit code via `ExitCodeGenerator` for the scheduler |
| DFSORT `SORT FIELDS=` | `ORDER BY` in the reader SQL; for file-to-file sorts, a sort `Tasklet` or external sort utility |
| DFSORT `INCLUDE/OMIT`, `OUTREC` | `ItemProcessor` filter (return `null`) / mapping |
| IDCAMS `REPRO`, `DELETE/DEFINE` | `Tasklet` or not needed (tables replace clusters) |
| `RESTART=stepname` | Restart the failed `JobExecution`; Spring Batch resumes at the failed step (§5.3) |
| COBOL checkpoint every N records | `chunk(N)` commit interval + reader state in `ExecutionContext` (§5.4) |
| SYSOUT report | Report writer step producing a file/PDF to an object store or report repository |
| Scheduler (CA-7/Control-M/TWS) | Enterprise scheduler invoking the job via CLI/REST, or Spring `@Scheduled` + ShedLock (§5.7) |

Batch code lands as follows:

```
src/main/java/io/spring/
├── batch/                                   # new adapter package
│   ├── BatchConfig.java                     # @EnableBatchProcessing, JobRepository, exit codes
│   ├── JobLaunchApi.java                    # optional internal REST trigger for the scheduler
│   └── dailyposting/                        # one package per JCL job (DLYPOST)
│       ├── DailyPostingJobConfig.java       # Job + Steps, mirrors JCL step order
│       ├── PostTransactionProcessor.java    # COBOL 2000-POST-TRANSACTION
│       └── PostingControlTotalsTasklet.java # COBOL 9000-WRITE-TOTALS
├── application/posting/PostingService.java  # shared with online ACUP if rules overlap
├── core/transaction/DailyTransaction.java   # copybook DALYTRAN
└── infrastructure/
    └── mainframe/                           # EBCDIC / copybook codecs (§3.2)
        ├── CopybookRecordReader.java
        └── PackedDecimal.java
src/main/resources/db/migration/
└── V2__spring_batch_metadata.sql            # BATCH_JOB_INSTANCE, ... (Phase 0; versions follow deploy order)
```

Batch steps reuse the same `core` repositories and `application` services as the REST
endpoints. Where online and batch COBOL programs duplicated a rule (common in
mainframe estates), migrate it once into `core`/`application` and call it from both
adapters.

### 2.3 DB2 and VSAM to the persistence layer

| Source | Target |
|---|---|
| DB2 table | Table created by a Flyway migration in `src/main/resources/db/migration` |
| DCLGEN / host variables | `core` entity fields (persistence-agnostic, as with `Article`) |
| Static embedded SQL (`EXEC SQL SELECT ... INTO :WS-...`) | Statement in `src/main/resources/mapper/<Entity>Mapper.xml`, bound by a `@Mapper` interface in `infrastructure/mybatis/mapper` |
| DB2 cursor (`DECLARE ... CURSOR`, `FETCH`) for screens | `readservice` query with cursor/offset paging (`ArticleReadService.xml` pattern) |
| DB2 RI, check constraints | Same constraints in DDL; validation in `application` for user-facing errors |
| DB2 identity/sequence | Database sequence; or app-generated IDs (the repo uses UUID strings in `Article`) — keep source keys for migrated data |
| VSAM KSDS | Table with primary key = VSAM key (keep the composite key columns, not a packed key string) |
| VSAM AIX / path | Secondary index (unique if `UNIQUEKEY`) |
| VSAM ESDS | Append-only table with an ordered surrogate key (`BIGINT` sequence) preserving RBA order |
| VSAM RRDS | Table keyed by relative record number |
| Multi-record-type VSAM file (`REDEFINES` by record type) | One table per record type, or a parent table + type-specific child tables |
| `OCCURS n TIMES` group | Child table (one row per occurrence) unless always read/written as a unit |
| Sequential file / GDG generation | Not a table: object-store or filesystem file, versioned by business date + run ID |
| Packed/zoned decimal | `NUMERIC(p,s)` column ↔ `BigDecimal` field |
| `PIC X(n)` with trailing spaces | `VARCHAR(n)`, trimmed on load; document the rule; use a MyBatis type handler if callers rely on padding |
| Dates as `PIC 9(8)`, `PIC S9(7) COMP-3` (CYYDDD), etc. | `DATE`/`TIMESTAMP` columns; sentinels (`00000000`, `99999999`) mapped to `NULL` or an explicit far-future date |

Persistence choice:

- **MyBatis (default).** The repository already uses MyBatis with the Data Mapper
  pattern (`MyBatisArticleRepository` implements `core.article.ArticleRepository`).
  Ported DB2 SQL stays visible and reviewable in mapper XML, which makes it easy to
  compare against the original `EXEC SQL` and preserves DB2 access-path tuning.
- **JPA (optional, per aggregate).** JPA is not a dependency today. If added, use it
  only for simple CRUD aggregates with no hand-tuned SQL, keep the `core` repository
  interface unchanged and put the JPA implementation next to the MyBatis ones in
  `infrastructure/repository`. A table is owned by exactly one persistence technology.
- **Type handlers** go in `io.spring.infrastructure.mybatis` (already registered via
  `mybatis.type-handlers-package`), next to `DateTimeHandler`; e.g. a handler that maps
  `CHAR` padded columns to trimmed strings.
- **Flyway** owns all DDL. Never let Hibernate `ddl-auto` or manual scripts change schema.

---

## 3. Data migration strategy

### 3.1 Overview

```
 Mainframe (system of record until cutover)              Target
 ┌─────────────────────┐   1. bulk unload   ┌──────────────────────┐
 │ DB2 z/OS tables     │ ─────────────────▶ │ Conversion pipeline  │
 │ VSAM clusters       │   (UNLOAD/REPRO,   │ copybook-driven      │
 │ Sequential / GDG    │    binary FTP)     │ EBCDIC → UTF-8       │
 └─────────┬───────────┘                    └──────────┬───────────┘
           │ 2. CDC from log point T0                  │ load (Flyway schema)
           ▼                                           ▼
 ┌─────────────────────┐   change events    ┌──────────────────────┐
 │ CDC capture         │ ─────────────────▶ │ CDC apply service     │──▶ Target RDBMS
 │ (DB2 log, VSAM/CICS │    (Kafka/MQ)      │ infrastructure/cdc    │
 │  logstreams)        │                    └──────────────────────┘
 └─────────────────────┘
           ▲ 3. reverse CDC (target → mainframe) after write ownership moves (§4)
```

Steps per data domain:

1. Create target schema via Flyway.
2. Record a consistent log point `T0` (DB2 LRSN/RBA, or quiesce point for VSAM).
3. Bulk unload as of `T0` in **binary** mode (never text-mode FTP, which corrupts packed
   decimal and binary fields) and convert (§3.2).
4. Start CDC apply from `T0`, with the domain's foreign keys not yet enforced (create
   them after the overlap, or `NOT ENFORCED` on Db2), since a CDC child insert can arrive
   before its unchanged parent's snapshot row; enforce and validate them once the bulk
   load has finished and reconciliation is clean. Bulk-loaded rows are stamped with `src_log_position = T0`
   and written with the same guarded upsert as CDC events (§3.3), so whichever of the
   snapshot row or a newer change arrives last, the newest position wins.
5. Reconcile (§3.4) until the domain is in steady sync, then proceed to §4 cutover.

### 3.2 EBCDIC-to-ASCII (UTF-8) conversion

Conversion is **field-by-field, driven by the copybook**. Never run a whole-file
code page translation: it corrupts packed decimal (`COMP-3`), binary (`COMP`/`COMP-4`/
`COMP-5`) and any `FOR BIT DATA` fields.

| COBOL definition | Storage | Conversion rule |
|---|---|---|
| `PIC X(n)` | EBCDIC characters | Decode with the dataset's code page (`Cp037`, `Cp1140`, `Cp500`, `Cp273`, ...) to Java `String`; trim per documented rule |
| `PIC 9(n)` / `PIC S9(n)` (zoned) | One digit per byte, sign overpunched in last byte (`C`/`F` = +, `D` = −) | Decode digits; read sign from the zone nibble of the last byte; apply implied decimal (`V`) |
| `PIC S9(n)V9(m) COMP-3` | Packed: two digits per byte, sign in last nibble | Unpack nibbles → `BigDecimal` with scale `m`; reject invalid nibbles |
| `PIC S9(n) COMP`/`COMP-4`/`BINARY` | Big-endian two's complement (2/4/8 bytes) | Read big-endian; respect `TRUNC` option for digit limits |
| `COMP-1`/`COMP-2` | IBM hexadecimal floating point (not IEEE) | Convert HFP → IEEE explicitly; flag as precision risk |
| `PIC G`/`PIC N` (DBCS) | Shift-out/shift-in or pure DBCS | Decode with the mixed/DBCS code page (e.g. `Cp930`, `Cp939`) |
| `REDEFINES` | Overlapping layouts | Choose layout by discriminator field (record-type byte); unknown types go to a reject file |
| `OCCURS DEPENDING ON` | Variable-length table | Read the ODO count first; compute offsets dynamically |
| `LOW-VALUES` / `HIGH-VALUES` | `X'00'` / `X'FF'` | Map to `NULL` / documented sentinel, never to control characters in text |

File format handling:

- `RECFM=FB`: fixed LRECL, no delimiters. `RECFM=VB`: each record prefixed by a 4-byte
  RDW (length includes the RDW); transfer with RDW preserved (`LOCSITE RDW` on z/OS FTP).
- DB2 unloads: prefer the DB2 UNLOAD utility in internal/binary format with its
  generated `LOAD` control statement as the layout definition, or `DELIMITED` format
  with `UNICODE` CCSID when the data has no binary columns.

Implementation in this codebase:

- Codec classes in `io.spring.infrastructure.mainframe` (copybook parser, record reader,
  packed/zoned decimal codecs). Prefer an established copybook library (e.g. JRecord,
  or IBM Record Generator output) over hand-written parsers; wrap it behind an interface
  so batch readers (§5) and the migration loader use the same code.
- The bulk loader is itself a Spring Batch job (`io.spring.batch.dataload.<dataset>`):
  copybook reader → mapping processor → a writer that calls the same per-item apply
  statements as CDC (§3.3) through the default `SIMPLE` executor, not
  `MyBatisBatchItemWriter`, whose row counts arrive only at flush, too late for the
  position guard to decide whether to change the data row; with reject files and
  control totals, so it gets restartability for free.

**Collation trap.** EBCDIC orders lowercase < uppercase < digits; ASCII/UTF-8 orders
digits < uppercase < lowercase. Any logic depending on key order (VSAM browse order,
control-break processing, merges of two sorted files, `>`/`<` comparisons on
alphanumeric keys) can change behaviour after conversion. Inventory these in §1 and
either (a) use an EBCDIC-equivalent collation in `ORDER BY` **and** in the cursor
predicates (`WHERE key > #{cursor}`), since a mismatch skips or repeats records, or (b) prove the keys
contain only one class of invariant characters: all digits `0-9`, or all letters `A-Z`
(single case, no accented or national characters). Mixed letter/digit keys sort
differently even in a single case (EBCDIC puts `A` before `1`, UTF-8 the reverse), and
accented letters differ too (Cp037 puts `É` before `A`).

### 3.3 CDC-based incremental sync

| Source | Capture options |
|---|---|
| DB2 for z/OS | IBM InfoSphere Data Replication (IIDR/CDC), Precisely Connect, Qlik Replicate (read DB2 log; requires `DATA CAPTURE CHANGES` on tables) |
| VSAM under CICS | IIDR for VSAM / CICS VR log streams, Precisely Connect; or application-level capture (CICS program writes a change record). Application-level capture misses batch updates, so a dataset that batch also writes (e.g. `ACCTMST` by `DLYPOST`) needs log-based capture that includes batch, or every batch writer must emit the same change records |
| VSAM batch-only | No log: compare-based delta (unload + diff against previous unload) after each batch cycle |

Apply side (target), in `io.spring.infrastructure.cdc`:

- Consumer reads change events (Kafka/MQ), converts the before/after images with the
  same copybook codecs, and applies them via MyBatis mapper statements
  (`insert ... on conflict do update` / `MERGE`) — not via `core` command services, so
  replicated data does not re-trigger business rules.
- **Idempotency:** each target row stores `src_log_position`; an event is applied only if
  its position is newer. Replays and bulk-load overlap are then harmless.
- **Ordering and atomicity:** partitioning by primary key preserves per-row order but
  splits a multi-row source transaction across consumers, so readers can briefly see
  part of it. For tables that must stay mutually consistent (e.g. account balance and
  its audit/transaction rows), and for any table with a unique secondary key (an insert
  reusing a deleted row's email must not overtake that delete), apply whole source units of work in source commit order: one
  ordered apply stream for that table group (or the CDC tool's transactional apply, which
  preserves commit order), each UOW committed as one target transaction. Spreading UOWs
  across partitions would let a later UOW commit before an earlier one. Reconciliation compares only up to a fully applied log position.
- **Deletes:** keep a key-position table `<table>_src_position` (primary key,
  `src_log_position`, `deleted`). Every apply (snapshot row, CDC upsert or delete) first
  runs a guarded upsert on it (`INSERT ... ON CONFLICT (pk) DO UPDATE ... WHERE
  excluded.src_log_position > <table>_src_position.src_log_position` on PostgreSQL; on Db2, `MERGE` retried
  on SQLCODE -803, since two concurrent `MERGE`s can both try to insert) and changes the data row
  only if that statement affected a row, in the same transaction. The primary-key
  conflict serialises concurrent writers for a key even when no data row exists, so
  neither a replayed older upsert nor a snapshot row racing a delete can resurrect it.
  Deleted keys are removed from the main table, so reads need no filter and a deleted
  row's unique values (e.g. an email) can be reused by a new key. Purge `deleted`
  position rows only after the bulk load has completed (no snapshot restart pending) and
  they are older than the maximum replay window.
- **Monitoring:** expose lag (source commit time vs apply time) and apply error counts
  as metrics; alert on lag above the agreed threshold (e.g. 60 s for online-facing data).
- **Reverse CDC:** once write ownership of an entity moves to Java (§4 Phase 4), capture
  target changes (transactional outbox table or Debezium on the target DB) and apply them
  back to DB2/VSAM so remaining COBOL batch and inquiries stay correct, and so fallback
  to the mainframe remains possible.

### 3.4 Data reconciliation

Run after the bulk load and continuously while CDC is active:

- Row counts per table/file, per partition (e.g. per branch or account range).
- Control totals: sums of monetary fields, hash totals of keys, counts per status code.
- Sampled full-record compare: decode the mainframe record and compare field-by-field
  against the target row.
- Reject files from conversion must be empty, or every reject approved by the data owner.

---

## 4. Strangler-pattern incremental cutover

### 4.1 Principles

- **One system of record per entity at any time.** Ownership moves per domain, never per
  field. The owning system takes writes; the other receives them via CDC/reverse CDC.
- **Routing, not big bang.** A routing layer sends each operation to mainframe or Java;
  routing is per transaction (and optionally per customer segment) and reversible by
  configuration.
- **Read before write.** Inquiry transactions move first, then updates, then batch for
  that domain.
- **Every step is reversible** until the decommission gate for that domain (§7).

### 4.2 Routing facade

- **Distributed callers** (ECI/IPIC, CICS web services, MQ): put an API gateway in front;
  the gateway routes each operation to the CICS endpoint or the Spring endpoint.
- **3270 users:** the new front end calls Spring endpoints for migrated functions; for
  functions not yet migrated it either links to the existing 3270 session or calls a
  CICS-exposed API (z/OS Connect or CICS web services) through the same gateway.
- **CICS-to-Java calls during transition:** COBOL programs that `LINK` to a migrated
  function can call the Spring endpoint via CICS web support (`EXEC CICS WEB CONVERSE`) or
  z/OS Connect API requester, so the function is implemented once. This is only safe
  for read-only callees or callees whose updates form their own unit of work: the HTTP
  call does not join the caller's CICS UOW, so a later `SYNCPOINT ROLLBACK` or abend
  leaves the Java commit in place. When the callee updates data inside the caller's
  UOW, migrate caller and callee together or add an explicit compensating call.
- Routing rules live in configuration with per-transaction flags:
  `MAINFRAME`, `SHADOW` (mainframe answers, Java called and compared), `JAVA`
  (Java answers, mainframe optionally shadowed), `JAVA_ONLY`.
- **Rolling back an update transaction** from `JAVA` to `MAINFRAME` is a drain, not a
  flag flip: (1) stop accepting updates for the domain (brief write freeze, reads
  continue) and hold the domain's Spring Batch jobs in the scheduler, (2) wait for
  in-flight Java requests and running jobs to finish, and settle every `FAILED` or
  `STOPPED` instance (an execution left `STARTING`, `STARTED` or `STOPPING` by a killed process is first marked
  `FAILED` in the `JobRepository`, as before any restart of it): restart it to `COMPLETED`, or, if the failure persists, run the job's
  documented backout step (§5.3), which reverses its committed chunks and deletes any
  output it already published, (3) wait until reverse-CDC
  lag is zero and the applied position covers the last Java commit, (4) restart forward
  CDC (mainframe → target) from the source position reached after reverse-CDC caught up,
  filtering out changes made by the reverse-CDC apply user so they do not loop back to
  Java, and route the domain's inquiries to `MAINFRAME` (lag-tolerant ones may return to Java once lag
  is back within SLA; read-after-write ones such as `ACIQ` stay until the next write cutover), (5) flip update routing (for every domain that shares an unsplit JCL writer with this one, since Phase 4 cut them over together, so they roll back together), release the domain's held JCL writers on the mainframe (keeping
  their Spring Batch replacements disabled), first cancelling runs whose job instance (business date
  plus cycle number, §5.2) the Spring Batch job already completed (`COMPLETED` in
  `BATCH_JOB_EXECUTION`),
  whose postings reverse CDC has already copied back, and releasing the runs of backed-out
  instances; if a completed run's output generation
  was not yet catalogued on the mainframe, transfer it before releasing its readers, and lift the freeze. Rehearse this procedure and time the freeze before Phase 4.

### 4.3 Phases

| Phase | Scope | System of record | Exit criteria |
|---|---|---|---|
| **0. Foundation** | Platform gaps (§0), CI/CD, environments, codecs, CDC pipeline, observability, inventory complete | Mainframe | Gaps closed; CDC lag within SLA in a test environment; inventory signed off |
| **1. Read replicas + shadow inquiries** | Bulk load + CDC mainframe→target for domain D; Java inquiry endpoints in `SHADOW` | Mainframe | Shadow mismatch rate below threshold (e.g. < 0.01 %) for N business days including a month-end |
| **2. Inquiry cutover** | Inquiry routing flag → `JAVA` per transaction, only for inquiries whose callers tolerate forward-CDC lag (agree the bound); an inquiry used right after a CICS update of the same record (e.g. `ACIQ` after `ACUP`) stays on `MAINFRAME` until Phase 4 | Mainframe (writes) | p95 latency within SLA; zero unexplained mismatches; rollback rehearsed |
| **3. Batch parallel run** | Spring Batch jobs for D run in parallel against a copy (§4.4, §5); production JCL still writes | Mainframe | Output diffs clean for N cycles incl. month-end/quarter-end (§6.1) |
| **4. Write cutover** | Update transactions → `JAVA` **and** every JCL job that writes D's entities → Spring Batch, in the same cutover (a job that also writes another domain's entities is split by domain first, or both domains cut over together), using the same drain in the other direction (freeze CICS updates, hold the JCL writers, restart any abended JCL writer run to completion on the mainframe (or back it out), since Spring Batch cannot resume a COBOL checkpoint, then wait until forward-CDC lag is zero and covers the last mainframe commit, record every job instance each JCL writer completed (from the scheduler history, not only the latest) so the scheduler refuses Spring Batch launches for exactly those instances, while a backed-out run stays launchable on Spring Batch, disable the JCL definitions so they cannot be resubmitted, and flip); reverse CDC target→mainframe on for remaining read-only mainframe consumers; a scheduler dependency from a Spring Batch writer to a mainframe reader also waits until reverse CDC has applied the writer's last commit; output files (GDGs) that mainframe readers still use are transferred back in binary, encoded with the copybook codec and catalogued as the new generation before the reader runs | **Java** for D | Reverse-CDC lag within SLA; mainframe read-only consumers of D still balance; rollback rehearsed |
| **5. Decommission D** | Remove routing to CICS, stop CDC for D, archive datasets | Java | §7 criteria met |

Online writes and mainframe batch writes to the same entities are cut over together
because reverse CDC only flows Java → mainframe: a JCL job still posting to a migrated
entity after Phase 4 would write to a copy whose changes never reach the system of
record. JCL jobs that only *read* D can stay on the mainframe, fed by reverse CDC.

Domains are sequenced by **low coupling and low risk first**: choose a domain with few
inbound calls from other COBOL programs, limited batch dependencies, and good test data.
Use the call graph and data-access matrix from §1 to find seams; tables written by many
programs across domains are migrated last or behind a single owning service.

### 4.4 Parallel-run reconciliation

**Online (shadow mode):**

- The gateway (or a filter in `io.spring.api`) duplicates the request to the non-answering
  system asynchronously; the response from the shadow system is discarded for the
  caller but sent to a comparator.
- Shadowed **update** transactions must not double-write: shadow updates run against an
  isolated copy, or the shadow path executes the command service in a transaction that
  is always rolled back after computing the result. Side effects that leave the
  transaction (`@Async` `START TRANSID` replacements, messages, files) go through an
  outbox table written in that transaction, so the rollback discards them too; the
  isolated copy's outbox relay is disabled or points at non-production sinks.
- The comparator normalises both responses into the same canonical JSON (field names
  from the `*Data` DTO, trimmed strings, `BigDecimal` with fixed scale, timestamps
  excluded or truncated) and records `match`/`mismatch` with the differing field paths.
  Payloads stored for triage have sensitive fields (account numbers, names, balances)
  masked or hashed, are readable only by the reconciliation team, and are purged after
  the retention period agreed with security.
- Mismatches are triaged daily into: migration defect, data sync lag, known accepted
  difference (documented), or mainframe defect (fix or preserve, decided by business owner).

**Batch (parallel run):**

- Both the JCL job and the Spring Batch job run on the same business date with the same
  input snapshot. The Java run writes to a parallel schema/output location.
- Compare outputs per §6.1 and compare database state after the run (row counts, control
  totals, full-row diff for changed rows).
- A domain cannot leave Phase 3 until parallel runs are clean for an agreed number of
  consecutive cycles, including at least one month-end and any quarter/year-end jobs.

---

## 5. Batch conversion guidance

### 5.1 Structure: one JCL job → one Spring Batch `Job`

- Keep a 1:1 mapping of job and step names during migration (`DLYPOST` → job
  `dailyPosting` with step names `STEP010`, `STEP020`, ... or descriptive names that
  reference the JCL step in a comment). This lets operators use existing run books and
  makes parallel-run comparison straightforward.
- Collapse steps that only exist because of mainframe mechanics (IEFBR14 deletes,
  IDCAMS `DELETE/DEFINE` of work files, IEBGENER copies, intermediate sorts feeding the
  next step) once parallel runs are clean — not before.
- Each COBOL program's main loop becomes an `ItemReader`/`ItemProcessor`/`ItemWriter`
  triple. Business logic goes in the processor, which delegates to `core`/`application`
  code so online and batch share rules.

### 5.2 Parameters and job identity

- Identifying `JobParameters` = what makes a run unique on the mainframe: business date
  (from the scheduler's `ODATE`/symbolic) and, where applicable, cycle number.
  `RUN.ID`-style incrementers are not used for business jobs, because they defeat restart.
- Non-identifying parameters carry options (`PARM=` flags, file paths).

### 5.3 Restart semantics (`RESTART=stepname`)

| Mainframe behaviour | Spring Batch implementation |
|---|---|
| Job abends in STEP030; operator resubmits with `RESTART=STEP030` | Re-launch the same job with the **same identifying parameters**; Spring Batch finds the failed `JobExecution` in the `JobRepository` and resumes at the failed step |
| Completed steps are skipped on restart | Default behaviour (`allowStartIfComplete=false`) |
| Some steps must always rerun (e.g. re-sort a work file, re-initialise a control record) | `allowStartIfComplete(true)` on those steps |
| Operator restarts from an earlier step (`RESTART=STEP010`) | Abandoning the failed execution (`JobOperator.abandon`) and starting a new instance does **not** undo chunks already committed by later steps, so it can post records twice. Allowed only when every step from the restart point is idempotent (e.g. a processed-key ledger checked by the writer) or a documented backout step reverses the committed effects first; this mirrors the mainframe practice of restoring datasets/image copies before an earlier-step restart |
| Job must not run twice for the same date | `JobInstanceAlreadyCompleteException` — Spring Batch refuses to rerun a completed instance |
| Limit on restarts | `startLimit(n)` on steps |
| `COND=EVEN` / `COND=ONLY` cleanup steps | `COND=EVEN` (always): flow transition `.on("*")`. Do not put cleanup in `JobExecutionListener.afterJob`: Spring Batch logs an exception thrown there without failing the job, so the scheduler sees a normal RC. `COND=ONLY` (only after an abend, not after a normal RC 8+ return): give normal high-RC returns their own exit statuses (`RC8`, `RC12`, §5.6), so `FAILED` means an uncaught exception, then route `.on("FAILED")` to the cleanup step. A cleanup step reached after a failure must end the flow with `.fail()`, otherwise its success marks the job `COMPLETED` and the restart is refused; make cleanup idempotent with `allowStartIfComplete(true)`. For `COND=EVEN`, use separate cleanup step beans for the success path (`.on("FAILED").fail()`, then `.on("*").end()`, so a cleanup abend still leaves the job restartable) and the failure path (ends with `.fail()`), so a shared wildcard transition does not fail a successful run |

The `BATCH_*` metadata tables (created by Flyway, §2.2) are the equivalent of the
scheduler's job history plus the restart information operators used to read from JES
output. They must live in the same database as the business data so that chunk commits
and step state are in one transaction.

### 5.4 Checkpoint semantics (commit interval and reader position)

COBOL batch programs typically commit every N records (`EXEC SQL COMMIT` or a checkpoint
call) and, on restart, reposition the input to the last checkpoint.

- **Commit interval:** `chunk(N)` with N taken from the COBOL checkpoint frequency as a
  starting point; tune for the target database.
- **Reader position:** use `ItemStream` readers (`FlatFileItemReader`, `JdbcCursorItemReader`,
  `MyBatisCursorItemReader`, `JdbcPagingItemReader`) with `saveState(true)`; their position
  is stored in the step `ExecutionContext` at each chunk commit and restored on restart.
  Custom copybook readers must extend `AbstractItemCountingItemStreamItemReader` (or
  implement `ItemStream`) so they inherit this behaviour.
- **Program working-storage accumulators** (running totals, control-break keys, counters
  written in the trailer) must be saved in the `ExecutionContext` in `ItemStream.update`
  and restored in `open`, otherwise restarted runs produce wrong trailers.
- **Cursor readers on tables the step also updates:** prefer a paging reader ordered by a
  stable key, or a `driving query` that selects keys up front, so restart repositioning is
  deterministic.
- **Writers must be idempotent or transactional** with the chunk: DB writers participate
  in the chunk transaction; file writers use `FlatFileItemWriter` (transactional buffering,
  restart truncation to the last committed position).
- **Skip/retry:** map COBOL "write to error file and continue" logic to `faultTolerant()`
  `skip(...)`/`skipLimit(...)` with a `SkipListener` writing the reject file; map
  "abend on first error" to no skip policy.

### 5.5 Datasets, GDGs and `DISP`

| JCL | Target |
|---|---|
| `DSN=PROD.DLYTRAN(0)` input | Resolve "current generation" to a concrete file (by business date) when the job is launched; store the resolved path as a job parameter. On restart the launcher reuses the path from the failed `JobExecution`'s parameters instead of resolving `(0)` again, so a restart reads the same file even if a new generation has arrived |
| `DSN=PROD.POSTED(+1)` output | Write to `<output>/posted/<businessDate>/<jobInstanceId>.tmp` (keyed by job instance, not execution, so a restart reopens the same file); rename to the final name (then fsync the directory, so the rename survives a host crash) in a separate `publish` tasklet step after the write step (not in `afterStep`, where Spring Batch logs exceptions without failing the step), so a failed rename fails the job. `publish` is idempotent: if the final file already exists and the `.tmp` file does not (a crash after the rename), it succeeds. A crash leaves the execution `STARTING`, `STARTED` or `STOPPING`, and Spring Batch refuses to restart it until the operator (or the scheduler agent, after confirming the process is gone) sets that execution and its step to `FAILED` in the `JobRepository` |
| `DISP=(NEW,CATLG,DELETE)` | Keep the temp file on step failure so `FlatFileItemWriter` (with `forceSync(true)`, so committed records survive a host crash) can truncate to the last committed offset on restart; delete it only when the instance is abandoned or the output is rebuilt from the start |
| GDG `LIMIT(n)` | Retention policy on the object store/filesystem that never deletes a generation still referenced by a job instance whose last execution is neither `COMPLETED` nor `ABANDONED`, or whose last execution is `ABANDONED` until the operator releases its input (a rerun from an earlier step, §5.3, starts a new instance on the same file) (the restart path passes that file, §5.5) |
| Temporary `&&TEMP` datasets | Job-scoped temp files (keyed by job instance) passed between steps and deleted by a `JobExecutionListener` when the job completes; kept on failure for restart |
| `DISP=OLD` (exclusive) | Lock keyed by dataset/resource name (e.g. a row in a Flyway-created lock table), acquired by every job that opens that resource, not only by the job's own launcher lock (§5.7), mirroring scheduler resource conditions |

### 5.6 Return codes and conditional execution

- Define a standard mapping: `COMPLETED` → RC 0, `COMPLETED_WITH_WARNINGS` (custom
  `ExitStatus`) → RC 4, `RC8` and `RC12` (custom `ExitStatus`es for a program that ends
  normally with that code) → RC 8 and RC 12, `FAILED` (uncaught exception, the abend equivalent) → RC 16 or
  the site's abend convention. Expose it via
  an `ExitCodeGenerator` that returns the highest RC across all step executions (like
  JES MAXCC), not only the final step's, and the abend RC when the job itself is `FAILED`
  (e.g. a `beforeJob` failure with no step executions), so the scheduler sees the same RC it saw from JES.
- Translate `COND=(4,LT)` and `IF/THEN/ELSE` into explicit flow transitions; write a unit
  test per transition (§6.3).

### 5.7 Scheduling

Two supported options; choose per estate:

1. **Keep the enterprise scheduler (recommended during migration).** Control-M/CA-7/TWS
   already holds calendars, dependencies and operations run books. Add agents on the
   target platform that run
   `java -jar app.jar --spring.profiles.active=batch --spring.batch.job.names=dailyPosting businessDate=2026-12-01 -inputFile=/data/dlytran/2026-12-01.dat`
   and read the process exit code. The agent wrapper resolves `-inputFile` (non-identifying)
   from the GDG generation on the first run and passes the failed execution's value on
   restart (§5.5). The `batch` profile sets
   `spring.main.web-application-type=none`, and `RealWorldApplication.main` must call
   `System.exit(SpringApplication.exit(context))` in batch mode; otherwise the embedded
   web server keeps the process alive and the `ExitCodeGenerator` code never reaches the
   scheduler. (Alternatively call an internal `io.spring.batch.JobLaunchApi` endpoint and
   poll the execution status; keep it off the public listener (an internal-only route or an extra Tomcat connector
   with a filter that serves `/internal/batch/**` only on that port and rejects it on the public one; `management.server.port` moves only
   actuator endpoints) and require a scheduler-only authority (e.g. `BATCH_LAUNCH` on the
   scheduler's service account, loaded by the same `JwtTokenFilter` role change as in §1)
   in `WebSecurityConfig`, since its default rule admits any authenticated user.) Mixed mainframe/Java dependency chains work unchanged
   during migration.
2. **In-application scheduling** for simple, self-contained schedules: Spring
   `@Scheduled` with cron expressions plus a distributed lock (ShedLock with a JDBC lock
   table created by Flyway) so only one instance launches a job; dependencies expressed
   as Spring Batch job flows (a parent job with `JobStep`s).

Either way: one launcher per job instance, idempotent launches (same parameters = same
instance), alerts on failure, and run history visible to operations.

### 5.8 Reports and outbound files

- SYSOUT reports: reproduce layout exactly (column positions, page breaks, headers)
  during parallel run so they can be diffed; modernise layout only after cutover.
- Outbound files to external parties: if the counterparty expects EBCDIC/fixed-length,
  encode with the same copybook codec in reverse; byte-identical output is the acceptance
  criterion (§6.1).

---

## 6. Testing strategy

### 6.1 Batch output diffing

- **Golden datasets.** For each job, capture from production (masked) or a mainframe test
  LPAR: all input files/tables as of the start of a cycle, and all outputs (files,
  reports, and table state) after the cycle. Include month-end, quarter-end, year-end,
  leap-day and empty-input cycles.
- **Comparison levels:**
  1. *Byte-level* for outbound interface files that must be identical (after encoding).
  2. *Field-level* for internal files: decode both sides with the copybook, compare per
     field, report key + field + expected + actual.
  3. *Table state:* row counts, control totals, and full-row diff keyed by primary key.
  4. *Reports:* line diff with masks for volatile content (run timestamp, job number,
     page count if pagination is allowed to differ).
- **Tolerance:** zero tolerance for monetary and key fields. Any accepted difference
  (e.g. a mainframe bug intentionally fixed) is listed in an allow-list file reviewed by
  the business owner.
- **Automation:** a diff tool (part of `src/test` or a sibling module) run in CI against
  the golden set for every change to a migrated job, and nightly in the parallel-run
  environment.

### 6.2 API contract tests

- **Controller contract tests** follow the existing style in `src/test/java/io/spring/api/`:
  `@WebMvcTest(AccountsApi.class)` + `@Import({WebSecurityConfig.class, JacksonCustomizations.class})`,
  mocked services (`@MockBean`) and RestAssured MockMvc assertions on status codes and JSON
  bodies (see `ArticlesApiTest`, `TestWithCurrentUser`).
- **Transaction equivalence cases:** for each CICS transaction, derive test cases from
  the BMS map/COMMAREA fields and the program's edit paragraphs: valid input, each field
  edit failure (→ 422 with the right field error), `NOTFND` (→ 404), `NOTAUTH` (→ 403),
  duplicate key, concurrent update.
- **Consumer-driven contracts** (Spring Cloud Contract or Pact) for distributed callers
  that used ECI/web services, so the routing switch in §4 is invisible to them.
- **OpenAPI spec** generated from the controllers and versioned; breaking changes fail CI.
- **GraphQL** endpoints, if used, get HTTP-level tests through `/graphql`, not only
  datafetcher unit tests.

### 6.3 Other test layers

| Layer | Approach | Existing example |
|---|---|---|
| Domain logic (`core`) | Plain JUnit 5 tests per ported paragraph, using cases from COBOL test decks and SME-provided examples; property-based tests for arithmetic (rounding, truncation, overflow vs `ON SIZE ERROR`) | `core/article/ArticleTest` |
| Application services | Unit tests with mocked repositories; integration tests through the service | `application/article/ArticleQueryServiceTest` |
| Persistence | `@MybatisTest` tests extending `DbTestBase` for every mapper/readservice statement, plus `@SpringBootTest` tests such as `ArticleRepositoryTransactionTest`, all run against the production database engine (Testcontainers) by pointing the `test` profile (`application-test.properties`, currently SQLite) at it rather than changing `DbTestBase` alone. Add `@ActiveProfiles("test")` to `RealworldApplicationTests` so the startup test uses it too, and give each test class a clean schema (e.g. truncate in `@AfterEach`), because `ArticleRepositoryTransactionTest` commits rows that a shared database would keep and that collide with other tests' fixtures. Keep `UNIQUE` constraints such as `articles.slug` in the schema port, and make `ArticleRepositoryTransactionTest` fail when no exception is thrown (its only assertion is in the `catch`), so a dropped constraint does not pass silently | `infrastructure/article/MyBatisArticleRepositoryTest`, `ArticleRepositoryTransactionTest` |
| Codecs | Round-trip tests (EBCDIC bytes → Java → EBCDIC bytes) for every copybook, including negative zoned/packed values, LOW/HIGH-VALUES, invalid packed data | — |
| Batch jobs | `spring-batch-test` (`JobLauncherTestUtils`, `StepScopeTestExecutionListener`) per job; flow tests for every RC transition | — |
| Restart | Inject a failure at record N; restart; assert output and DB state are identical to an uninterrupted run | — |
| CDC | Replay a captured change stream twice and out of order within a key range; assert idempotent final state | — |
| Performance | Batch: full-volume run inside the batch window with headroom (e.g. ≤ 70 % of window). Online: load test at peak TPS from SMF 110 with p95 at or below current CICS response time | — |
| Security | Every migrated endpoint has an authorization test; RACF profile mapping reviewed | `WebSecurityConfig` rules |

### 6.4 Environments and data

- Masked copies of production data for test environments (PII/PCI from §1.4).
- A parallel-run environment fed by the production CDC stream (read-only to the
  mainframe) for shadow mode and batch parallel runs.

---

## 7. Decommission criteria

A domain (and finally the whole workload) is decommissioned only when **all** of the
following hold. Each item has a named approver.

### 7.1 Per-domain gate

- [ ] All inventory items for the domain have a final disposition and are either migrated,
      replaced or formally retired (§1.5).
- [ ] All transactions for the domain route `JAVA_ONLY` for at least one full business
      cycle including month-end (and quarter/year-end where those jobs exist).
- [ ] Zero CICS transaction invocations for the domain's TRANIDs (SMF 110 / CICS statistics)
      over the agreed observation period.
- [ ] All batch jobs for the domain run only on Spring Batch; scheduler definitions for
      the JCL versions are disabled, then deleted.
- [ ] Parallel-run and shadow reconciliation closed with no open mismatches.
- [ ] Reverse CDC turned off with no remaining mainframe consumers of the domain's data
      (verified via data-access matrix and dataset access monitoring, e.g. SMF 14/15/42
      and DB2 accounting traces showing no reads).
- [ ] Outbound interfaces re-pointed and confirmed by every counterparty.
- [ ] Rollback window expired and rollback path formally retired by the business owner.
- [ ] Operations run books, alerting and on-call ownership handed over.

### 7.2 Workload-wide gate

- [ ] All domains passed §7.1.
- [ ] Historical data archived with a documented retention policy and a tested retrieval
      path (regulatory/legal holds honoured); archived files stored with their copybooks
      and code page metadata.
- [ ] Audit and compliance sign-off: audit trails, SOX/PCI controls, access reviews
      reproduced on the target platform.
- [ ] Disaster recovery tested on the target platform (RPO/RTO at or better than the
      mainframe's).
- [ ] Performance SLAs met for 3 consecutive months.
- [ ] Software licences (CICS, DB2, COBOL compiler, scheduler, CDC tooling, sort utilities)
      and MIPS/MSU capacity contracts identified for termination with dates.
- [ ] Final backups of all datasets and load libraries retained per policy; then CICS
      regions, DB2 subsystems and datasets are deleted.

---

## Appendix A: Worked example (account domain)

Illustrative only; names are hypothetical and show how one slice lands in this repo.

**Source:**

- CICS `ACIQ` (program `ACCTINQ`, map `ACIQMAP`): inquire account by account number,
  reads VSAM KSDS `ACCTMST` (key: 11-byte account number), copybook `ACCTREC`.
- CICS `ACUP` (program `ACCTUPD`): update credit limit and status; `READ UPDATE` +
  `REWRITE` on `ACCTMST`, inserts an audit row into DB2 table `ACCT_AUDIT`.
- JCL `DLYPOST`: `STEP010` DFSORT the daily transaction file by account; `STEP020`
  `PGM=POSTTRAN` applies transactions to `ACCTMST` with a checkpoint every 5,000 records;
  `STEP030` `PGM=POSTRPT` prints control totals; `COND=(4,LT)` on `STEP030`.

**Target:**

| Source | Target |
|---|---|
| `ACCTMST` + `ACCTREC` | Table `accounts` (`V3__create_account_tables.sql`), entity `core/account/Account`, `core/account/AccountRepository`, `infrastructure/repository/MyBatisAccountRepository`, `mapper/AccountMapper.xml` |
| `ACCT_AUDIT` | Table `account_audit`; inserted in the same `@Transactional` method as the account update |
| `ACIQ` | `GET /accounts/{accountId}` in `api/AccountsApi`, with an opaque account ID in the path, never the account number, which would reach gateway access logs and error bodies (lookup by account number: `POST /accounts/search` with the number in the body) → `application/AccountQueryService` → `infrastructure/mybatis/readservice/AccountReadService` → `application/data/AccountData`; this, the search and `ACUP` each need a role check (from the transaction's RACF profile, §1) and an account-scope check in `AuthorizationService`, since `WebSecurityConfig`'s default rule only requires sign-in |
| `ACUP` | `PUT /accounts/{accountId}` → `application/account/AccountCommandService.updateAccount(Account, UpdateAccountParam)`; `READ UPDATE`/`REWRITE` → optimistic version check in `AccountMapper.update`; `RESP(NOTFND)` → `ResourceNotFoundException`; production logging keeps `io.spring.infrastructure.mybatis.mapper` above `DEBUG` (it is `DEBUG` today), or MyBatis logs account IDs and credit limits as SQL parameters |
| `DLYPOST` | `io.spring.batch.dailyposting.DailyPostingJobConfig`: step `sortTransactions` (reader `ORDER BY account_number` once input is in a staging table, otherwise a sort tasklet), step `postTransactions` (`chunk(5000)`, copybook reader from `infrastructure/mainframe`, `PostTransactionProcessor` calling `Account.post(...)` in `core`), step `controlTotals` (tasklet) reached only when both `sortTransactions` and `postTransactions` exit `COMPLETED` or `COMPLETED_WITH_WARNINGS` (RC ≤ 4), because an unqualified `COND=(4,LT)` tests every earlier step. `postTransactions` runs after any normal sort RC, as `STEP020` has no `COND`; an abend (`FAILED`) in the sort ends the job |
| Restart from `STEP020` | Relaunch with same `businessDate`; resumes `postTransactions` at the last committed chunk; running totals restored from `ExecutionContext` |

**Cutover for this domain:** bulk load `ACCTMST`/`ACCT_AUDIT` → CDC → `ACIQ` shadow →
`DLYPOST` parallel run → `ACIQ` and `ACUP` on Java (`ACIQ` reads right after `ACUP`, so it cannot move first; see Phase 2) and Spring Batch `dailyPosting`
replacing `DLYPOST` in the same cutover (both write `ACCTMST`), with reverse CDC to
`ACCTMST` and `ACCT_AUDIT` (each Java transaction applied on the mainframe as one UOW, in commit order, e.g. a CICS or RRS-coordinated unit spanning recoverable VSAM and Db2, so a rollback or a mainframe reader never sees an account change without its audit row; a reader that combines both reads them in one unit of work with read stability, as it must on the mainframe today) for any remaining mainframe readers → reverse CDC off → decommission per §7.1.
