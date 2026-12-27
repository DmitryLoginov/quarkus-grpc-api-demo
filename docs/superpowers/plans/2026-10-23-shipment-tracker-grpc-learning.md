# Shipment Tracker gRPC Learning Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

> Этот план предназначен для самостоятельной реализации пользователем. Ассистент применяет указанные execution skills и пишет код только после отдельной прямой просьбы; по умолчанию он выполняет review.

**Goal:** Построить в одном Quarkus-модуле учебный Shipment Tracker, демонстрирующий unary gRPC Java API, headers, error trailers и обработку ошибок.

**Architecture:** Protobuf-контракт генерирует стандартные grpc-java base classes и blocking stub. Quarkus CDI регистрирует service и interceptors, потокобезопасный repository хранит данные в памяти, а `@QuarkusTest` выполняет реальные RPC; последний этап добавляет тонкий клиентский adapter.

**Tech Stack:** Java 21, Maven, Quarkus 3.40.1.1 LTS, `quarkus-grpc`, Protocol Buffers, grpc-java, JUnit 5.

**Spec:** `docs/superpowers/specs/2026-10-23-shipment-tracker-grpc-learning-design.md`

## Global Constraints

- Один Maven-модуль; package реализации `dev.ldv.shipment`, generated package `dev.ldv.shipment.grpc`.
- Только unary RPC; `stream` в service contract запрещён.
- Сервер использует `ShipmentTrackerGrpc.ShipmentTrackerImplBase` и `StreamObserver`.
- Клиент инжектирует `Channel` и создаёт из него `ShipmentTrackerBlockingStub`; Mutiny API запрещён в production-коде и тестах.
- Хранилище только in-memory и потокобезопасное; REST, persistence, TLS и отдельные приложения вне скоупа.
- Пользователь реализует задачи по порядку и передаёт каждый stage на ревью до перехода к следующему.
- Ассистент коммитит только документацию и `AGENTS.md`; implementation commits принадлежат пользователю.

## Review Focus

- Конкурентные mutation: из пары create одного id успешен ровно один (`ALREADY_EXISTS` для второго), как и из пары одинаковых update (`FAILED_PRECONDITION` для второго); проверяется в Stage 2.
- Ошибка смены статуса не изменяет сохранённое отправление; проверяется в Stage 2.
- Отсутствующий/невалидный correlation id не достигает service и repository; проверяется в Stage 3.
- Metadata и `Context` не протекают между последовательными вызовами; проверяется в Stages 3 и 5.
- Неизвестная server exception не раскрывает исходный message и получает `INTERNAL_ERROR` с уникальным UUID; проверяется в Stage 4.

---

### Task 1: Quarkus foundation и `CreateShipment`

**Stage specification:** `docs/stages/01-bootstrap-unary-rpc.md`

**Files:**

- Modify: `pom.xml`
- Create: `src/main/proto/shipment_tracker.proto`
- Create: `src/main/java/dev/ldv/shipment/ShipmentRepository.java`
- Create: `src/main/java/dev/ldv/shipment/ShipmentTrackerService.java`
- Create: `src/main/resources/application.properties`
- Create: `src/test/java/dev/ldv/shipment/ShipmentTrackerServiceTest.java`

**Interfaces:**

- Produces: unary `CreateShipment(CreateShipmentRequest) returns (Shipment)`.
- Produces: `ShipmentRepository` with thread-safe save/clear behavior used by later tasks.
- Produces: injectable `Channel` named `shipment-tracker`, из которого создаётся `ShipmentTrackerBlockingStub`.

- [x] **Step 1: Write the failing integration test**

Add `createShipmentReturnsCreatedShipment`: request `SHP-001`/`Moscow`; assert id, destination and `CREATED` from the blocking stub.

- [x] **Step 2: Run the test and verify the missing Quarkus/protobuf types make it fail**

Run: `mvn test -Dtest=ShipmentTrackerServiceTest`

Expected: FAIL before the contract and service exist.

- [x] **Step 3: Configure Quarkus 3.40.1.1 and define the exact Stage 1 protobuf contract**

Follow the messages, field numbers, enum values, unary service signature and exact separate-server/client port properties in the stage specification; generate code with the Quarkus Maven plugin.

- [x] **Step 4: Implement repository and `ShipmentTrackerService#createShipment`**

Extend `ShipmentTrackerImplBase`; emit one `Shipment(CREATED)` and complete the observer.

- [x] **Step 5: Run verification**

Run: `mvn test`

Expected: BUILD SUCCESS and the integration test passes via blocking stub.

- [x] **Step 6: Пользователь создаёт implementation commit и запрашивает Stage 1 review**

Commit only the implementation changes you made; include test output in the review request.

### Task 2: Validation, state transitions и statuses

**Stage specification:** `docs/stages/02-validation-status-errors.md`

**Files:**

- Modify: `src/main/proto/shipment_tracker.proto`
- Modify: `src/main/java/dev/ldv/shipment/ShipmentRepository.java`
- Modify: `src/main/java/dev/ldv/shipment/ShipmentTrackerService.java`
- Create: focused domain exception/mapper files under `src/main/java/dev/ldv/shipment/`
- Modify: `src/test/java/dev/ldv/shipment/ShipmentTrackerServiceTest.java`

**Interfaces:**

- Consumes: Stage 1 repository, service and blocking test client.
- Produces: unary `GetShipment` and `UpdateShipmentStatus`.
- Produces: exact status/description mapping from the Stage 2 table.

- [x] **Step 1: Add failing happy-path and status-code tests**

Cover create/get, legal transition chain, blank fields, missing shipment, duplicate id, invalid enum and illegal transitions. Add concurrent duplicate-create and same-transition update tests; assert only one success in each pair.

- [x] **Step 2: Run the focused tests and confirm new RPC/behavior failures**

Run: `mvn test -Dtest=ShipmentTrackerServiceTest`

Expected: FAIL for absent generated methods and/or missing status mapping.

- [x] **Step 3: Extend `.proto`, repository and domain behavior**

Use the exact RPC names, request fields and transition graph in the stage specification. Make create uniqueness atomic and failed updates non-mutating.

- [x] **Step 4: Map domain failures to exact grpc-java `Status` values**

Return one `onError` for failure; retain one `onNext` plus `onCompleted` for success. Do not add custom trailers yet.

- [x] **Step 5: Run verification**

Run: `mvn test`

Expected: all Stage 1–2 tests pass, including a valid RPC after an error.

- [x] **Step 6: Пользователь создаёт implementation commit и запрашивает Stage 2 review**

Include the domain error → status table and test output in the review request.

### Task 3: Correlation headers

**Stage specification:** `docs/stages/03-metadata-headers.md`

**Files:**

- Create: `src/main/java/dev/ldv/shipment/grpcmeta/GrpcMetadata.java`
- Create: `src/main/java/dev/ldv/shipment/grpcmeta/CorrelationIdServerInterceptor.java`
- Modify: `src/main/java/dev/ldv/shipment/ShipmentTrackerService.java`
- Modify/Create: test helpers and integration tests under `src/test/java/dev/ldv/shipment/`

**Interfaces:**

- Consumes: all three unary RPCs and blocking stub.
- Produces: required ASCII header `x-correlation-id` and a `Context.Key<String>`.
- Produces: success response header echoing the request value.

- [x] **Step 1: Add failing metadata tests**

Assert echo for `corr-create-001`, rejection of missing/blank/overlong/invalid values, repository non-mutation and isolation of two different ids.

- [x] **Step 2: Run the focused tests and verify headers are absent/unvalidated**

Run: `mvn test -Dtest=ShipmentTrackerServiceTest`

Expected: FAIL on header assertions.

- [x] **Step 3: Define shared keys and implement `CorrelationIdServerInterceptor`**

Use `Contexts.interceptCall`, a forwarding server call and the exact validation rules/descriptions in the stage specification.

- [x] **Step 4: Attach/capture metadata through client interceptors in all integration tests**

Use `MetadataUtils`; update older tests to send a valid header while retaining their original assertions.

- [x] **Step 5: Run verification**

Run: `mvn test`

Expected: all Stage 1–3 tests pass with no context leakage.

- [x] **Step 6: Пользователь создаёт implementation commit и запрашивает Stage 3 review**

Explain the request header → `Context` → response header lifecycle.

### Task 4: Error trailers

**Stage specification:** `docs/stages/04-error-trailers.md`

**Files:**

- Modify: `src/main/java/dev/ldv/shipment/grpcmeta/GrpcMetadata.java`
- Create: `src/main/java/dev/ldv/shipment/grpcmeta/GrpcErrorMapper.java`
- Create: `src/main/java/dev/ldv/shipment/grpcmeta/GrpcCallExecutor.java`
- Modify: `src/main/java/dev/ldv/shipment/grpcmeta/CorrelationIdServerInterceptor.java`
- Modify: `src/main/java/dev/ldv/shipment/ShipmentTrackerService.java`
- Create: `src/test/java/dev/ldv/shipment/grpcmeta/GrpcErrorMapperTest.java`
- Create: `src/test/java/dev/ldv/shipment/UnexpectedServerErrorTest.java`
- Modify: integration tests under `src/test/java/dev/ldv/shipment/`

**Interfaces:**

- Consumes: Stage 2 status mapping and Stage 3 metadata interceptor.
- Produces: `x-error-code` and per-call UUID `x-error-id` on every application error.
- Produces: safe `INTERNAL/Internal server error/INTERNAL_ERROR` fallback.

- [x] **Step 1: Add failing trailer tests for every error class**

Assert exact error-code table, parse every error id with `UUID.fromString`, compare ids from two failures, and assert success has neither error key.

- [x] **Step 2: Add a failing unit test for unknown exception sanitization**

Input `RuntimeException("database password: secret")`; assert `INTERNAL`, `Internal server error`, `INTERNAL_ERROR`, valid UUID and absence of the secret. Add an `@QuarkusTest` with a mocked repository to prove the same contract through a real blocking-stub RPC.

- [x] **Step 3: Run focused tests and verify they fail on absent trailers/mapper**

Run: `mvn test -Dtest=ShipmentTrackerServiceTest,GrpcErrorMapperTest,UnexpectedServerErrorTest`

Expected: FAIL before the centralized mapper exists.

- [x] **Step 4: Implement per-call trailers and central error mapping**

Use fresh `Metadata` per error and mandatory `GrpcCallExecutor` boundaries around every service operation; reuse the same contract for service errors and correlation interceptor errors. Preserve all previous statuses/descriptions.

- [x] **Step 5: Run verification**

Run: `mvn test`

Expected: all tests pass; success responses have correlation headers and no custom error trailers.

- [x] **Step 6: Пользователь создаёт implementation commit и запрашивает Stage 4 review**

Include the final domain error → status → description → error-code table.

### Task 5: Blocking client adapter

**Stage specification:** `docs/stages/05-blocking-client.md`

**Files:**

- Create: `src/main/java/dev/ldv/shipment/client/ShipmentClientResult.java`
- Create: `src/main/java/dev/ldv/shipment/client/ShipmentTrackerClient.java`
- Create: `src/test/java/dev/ldv/shipment/client/ShipmentTrackerClientTest.java`

**Interfaces:**

- Consumes: injected `Channel`, created from it `ShipmentTrackerBlockingStub`, `GrpcMetadata` keys and all three unary RPCs.
- Produces: exact three public client methods and `Success`/`Failure` records specified in Stage 5.

- [x] **Step 1: Add failing component tests**

Cover successful create/get/update, not found, duplicate, invalid transition, invalid correlation id, valid UUIDs, recovery after failure and per-call isolation.

- [x] **Step 2: Run focused tests and verify the client API is absent**

Run: `mvn test -Dtest=ShipmentTrackerClientTest`

Expected: FAIL before client types exist.

- [x] **Step 3: Implement `ShipmentClientResult` and `ShipmentTrackerClient`**

Create fresh metadata and a derived stub per call. Catch `StatusRuntimeException` and copy status, description and optional trailer values without client-side validation or retry.

- [x] **Step 4: Run focused and full verification**

Run: `mvn test -Dtest=ShipmentTrackerClientTest`

Expected: focused tests pass.

Run: `mvn test`

Expected: all transport-level and adapter-level tests pass.

- [x] **Step 5: Check global constraints**

Run: `rg "io\.smallrye\.mutiny|MutinyShipmentTrackerGrpc" src`

Run: `rg "rpc\s+\w+\s*\(\s*stream|returns\s*\(\s*stream" src/main/proto`

Expected: both searches have no matches.

- [x] **Step 6: Пользователь создаёт implementation commit и запрашивает final review**

Request review against Stage 5 and the global criteria in the design document.
