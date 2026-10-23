# Stage 1. Quarkus, protobuf и первый unary RPC

## Цель

Превратить исходный Maven-проект в минимальное Quarkus-приложение и выполнить первый настоящий unary gRPC-вызов через стандартный Java gRPC API.

После этапа запрос `CreateShipment` проходит через generated blocking stub, Quarkus gRPC server и service implementation, а ответ проверяется интеграционным тестом.

## Краткая теория

gRPC-контракт описывается в `.proto`: service задаёт RPC-методы, messages — сериализуемые request/response-типы. Для unary RPC клиент посылает ровно одно сообщение и получает ровно одно сообщение. Quarkus во время Maven lifecycle генерирует Java messages, `ShipmentTrackerGrpc.ShipmentTrackerImplBase` для сервера и `ShipmentTrackerGrpc.ShipmentTrackerBlockingStub` для синхронного клиента.

Стандартная серверная реализация принимает request и `StreamObserver<Response>`. Успешный unary-вызов должен ровно один раз вызвать `onNext(response)`, затем `onCompleted()`. Вызов service class напрямую не проверяет transport, serialization и регистрацию сервиса, поэтому нужен `@QuarkusTest` с gRPC-клиентом.

Quarkus также генерирует Mutiny-типы. Сам факт генерации допустим, но использовать их в коде этого проекта нельзя.

## Материалы

- [Quarkus: gRPC reference guide](https://quarkus.io/guides/grpc-reference)
- [Quarkus: code generation](https://quarkus.io/guides/grpc-generation-reference)
- [Quarkus: implementing a service with the default gRPC API](https://quarkus.io/guides/grpc-service-implementation#implementing-a-service-with-the-default-grpc-api)
- [Quarkus: blocking stub injection](https://quarkus.io/guides/grpc-service-consumption#blocking-stub)
- [gRPC Java basics](https://grpc.io/docs/languages/java/basics/)
- [Protocol Buffers: proto3 language guide](https://protobuf.dev/programming-guides/proto3/)

## Техническое задание

### 1. Maven и Quarkus

Обнови `pom.xml`:

- сохрани координаты `dev.ldv:quarkus-grpc-api-demo:1.0-SNAPSHOT` и Java 21;
- импортируй `io.quarkus.platform:quarkus-bom:3.40.1.1` через `dependencyManagement`;
- добавь `io.quarkus:quarkus-grpc`;
- добавь `io.quarkus:quarkus-junit5` со scope `test`;
- настрой `io.quarkus.platform:quarkus-maven-plugin` той же версии с `extensions=true` и goals `build`, `generate-code`, `generate-code-tests`;
- настрой современную версию Maven Surefire, совместимую с JUnit 5.

Не добавляй REST, Mutiny-клиент, persistence или сторонний protobuf plugin.

### 2. Protobuf-контракт

Создай `src/main/proto/shipment_tracker.proto`:

- `syntax = "proto3"`;
- proto package: `shipment.v1`;
- `option java_package = "dev.ldv.shipment.grpc"`;
- `option java_multiple_files = true`;
- service `ShipmentTracker`;
- unary RPC `CreateShipment(CreateShipmentRequest) returns (Shipment)`.

Контракт сообщений:

| Message/enum | Поля |
|---|---|
| `CreateShipmentRequest` | `string shipment_id = 1`, `string destination = 2` |
| `Shipment` | `string shipment_id = 1`, `string destination = 2`, `ShipmentStatus status = 3` |
| `ShipmentStatus` | `SHIPMENT_STATUS_UNSPECIFIED = 0`, `CREATED = 1`, `IN_TRANSIT = 2`, `DELIVERED = 3` |

Ни один RPC не содержит `stream`.

### 3. Хранилище

Создай `dev.ldv.shipment.ShipmentRepository` как `@ApplicationScoped` bean. Храни данные только в памяти и используй потокобезопасную структуру. На этом этапе достаточно операции сохранения и, при необходимости тестов, очистки состояния. Generated protobuf message можно хранить непосредственно: отдельная persistence model пока не нужна.

### 4. Сервис

Создай `dev.ldv.shipment.ShipmentTrackerService`:

- аннотируй `@GrpcService`;
- наследуйся от `ShipmentTrackerGrpc.ShipmentTrackerImplBase`;
- переопредели `createShipment(CreateShipmentRequest, StreamObserver<Shipment>)`;
- собери `Shipment` с теми же `shipment_id` и `destination`, статусом `CREATED`;
- сохрани его, вызови `onNext` ровно один раз и затем `onCompleted` ровно один раз.

Валидация и специальные ошибки появятся в Stage 2. Не используй `Uni`, `Multi` и generated Mutiny service.

### 5. Интеграционный тест

Создай `src/test/java/dev/ldv/shipment/ShipmentTrackerServiceTest.java` с `@QuarkusTest`.

Инжектируй `io.grpc.Channel` через `@GrpcClient("shipment-tracker")` и создай `ShipmentTrackerGrpc.ShipmentTrackerBlockingStub` вызовом `ShipmentTrackerGrpc.newBlockingStub(channel)`.

Зафиксируй отдельный gRPC Java server и клиент к нему в `src/main/resources/application.properties`:

```properties
quarkus.grpc.server.use-separate-server=true
quarkus.grpc.server.port=9000
quarkus.grpc.server.test-port=9001
quarkus.grpc.clients.shipment-tracker.host=localhost
quarkus.grpc.clients.shipment-tracker.port=9000
quarkus.grpc.clients.shipment-tracker.test-port=9001
quarkus.grpc.clients.shipment-tracker.plain-text=true
```

Таким образом обычный запуск использует порт `9000`, а `@QuarkusTest` — `9001`; тест не зависит от неявных defaults. Не создавай `ManagedChannel` вручную и не используй in-process transport.

Обязательный сценарий `createShipmentReturnsCreatedShipment`:

- отправляет `shipment_id = "SHP-001"` и `destination = "Moscow"`;
- получает ответ через blocking stub;
- проверяет оба строковых поля и `status == CREATED`.

Тест не вызывает `ShipmentTrackerService` напрямую и не mock-ит stub.

## Критерии приёмки

- `mvn compile` генерирует `ShipmentTrackerGrpc`, message-классы и компилирует сервис.
- `mvn test` проходит с интеграционным gRPC-вызовом.
- Service class наследуется от `ShipmentTrackerGrpc.ShipmentTrackerImplBase`.
- Тест инжектирует `Channel` и использует созданный из него `ShipmentTrackerBlockingStub`.
- В production-коде и тестах нет `Uni`, `Multi`, `MutinyShipmentTrackerGrpc` и импортов `io.smallrye.mutiny`.
- В контракте есть только unary RPC.
- Generated sources не добавлены в Git и не редактировались вручную.
- Изменения этапа не добавляют возможности вне описанного скоупа.

## Самопроверка

```powershell
mvn compile
mvn test
rg "io\.smallrye\.mutiny|MutinyShipmentTrackerGrpc" src
rg "rpc\s+\w+\s*\(\s*stream|returns\s*\(\s*stream" src/main/proto
git status --short
```

Обе команды `rg` должны завершиться без совпадений.

## Что передать на ревью

- diff `pom.xml`, `.proto`, production-кода, теста и test configuration;
- вывод `mvn test`;
- короткое пояснение, как blocking stub находит тестовый gRPC server.
