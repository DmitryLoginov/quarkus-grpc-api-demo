# Shipment Tracker gRPC

Учебное приложение на Quarkus, демонстрирующее полный цикл unary gRPC-вызова через стандартный gRPC Java API: от protobuf-контракта и generated blocking stub до заголовков, error trailers и типизированного клиентского результата.

Проект намеренно остаётся небольшим: один Maven-модуль, in-memory хранилище и три unary RPC. В нём нет Mutiny API, streaming RPC, REST, базы данных и TLS — фокус сохранён на механике gRPC.

## Стек

- Java 21;
- Quarkus 3.40.1.1 LTS;
- Maven;
- Protocol Buffers и grpc-java;
- JUnit 5 и `@QuarkusTest`.

## gRPC API

Контракт находится в [`shipment_tracker.proto`](src/main/proto/shipment_tracker.proto).

| RPC | Назначение |
|---|---|
| `CreateShipment` | Создать отправление в статусе `CREATED` |
| `GetShipment` | Получить отправление по идентификатору |
| `UpdateShipmentStatus` | Выполнить допустимый переход между статусами |

Все RPC — unary. Сервер наследует generated `ShipmentTrackerGrpc.ShipmentTrackerImplBase`, а клиент использует generated `ShipmentTrackerBlockingStub`.

## Как проходит вызов

```mermaid
flowchart LR
    Client[ShipmentTrackerClient] -->|derived BlockingStub<br/>+ request Metadata| Interceptor[CorrelationIdServerInterceptor]
    Interceptor -->|валидный Context| Service[ShipmentTrackerService]
    Service --> Executor[GrpcCallExecutor]
    Executor --> Repository[ShipmentRepository]
    Executor -->|Throwable| Mapper[GrpcErrorMapper]
    Interceptor -->|ошибка header| Mapper
    Mapper -->|Status + error trailers| Client
```

Успешный вызов проходит через interceptor и service к репозиторию, после чего `GrpcCallExecutor` завершает `StreamObserver` последовательностью `onNext` → `onCompleted`.

Ошибка обнаруживается либо interceptor-ом до вызова service, либо внутри прикладной операции. `GrpcErrorMapper` формирует единый внешний контракт: gRPC status, безопасное description, `x-error-code` и уникальный `x-error-id`. Клиентский adapter преобразует `StatusRuntimeException` в `ShipmentClientResult.Failure`.

## Компоненты

| Компонент | Ответственность |
|---|---|
| `shipment_tracker.proto` | Публичный контракт сообщений, enum и трёх unary RPC |
| `ShipmentTrackerService` | Transport adapter: собирает прикладной сценарий для каждого RPC |
| `ShipmentRepository` / `InMemoryShipmentRepository` | Потокобезопасное хранение и атомарные create/update операции |
| `ShipmentStateValidator` | Правила переходов `CREATED` → `IN_TRANSIT` → `DELIVERED` |
| `ShipmentException`, `ErrorCode` | Внутреннее представление ожидаемых доменных ошибок |
| `GrpcMetadata` | Общие metadata keys и ключ correlation id в `Context` |
| `CorrelationIdServerInterceptor` | Проверка `x-correlation-id`, заполнение `Context` и response header |
| `GrpcCallExecutor` | Взаимоисключающее завершение unary-вызова: success либо error |
| `GrpcErrorMapper`, `GrpcErrorCode` | Преобразование ошибок в публичные status, description и trailers |
| `ShipmentTrackerClient` | Клиентский adapter поверх blocking stub и per-call metadata |
| `ShipmentClientResult` | Типизированные исходы `Success` и `Failure` |

`ShipmentTrackerExceptionHandlerProvider` сохранён как неактивный `@Deprecated`-пример предыдущего этапа эволюции обработки ошибок. В текущем runtime-контракте он не участвует.

## Принятые подходы

### Стандартный gRPC Java API

Production-код работает с generated `ImplBase`, `StreamObserver`, `Channel` и `BlockingStub`. Сгенерированные Mutiny interfaces и stubs не используются.

### Metadata принадлежит одному вызову

Базовый blocking stub неизменяем и безопасно переиспользуется. Для каждого RPC клиент создаёт новые `Metadata`, client interceptor и derived stub. Mutable metadata не разделяется между вызовами.

### Разделение внутренних и публичных ошибок

`ErrorCode` описывает внутреннюю доменную причину, а `GrpcErrorCode` — стабильное значение wire contract. Неожиданные исключения возвращаются как `INTERNAL / Internal server error / INTERNAL_ERROR`; исходное сообщение и stack trace клиенту не раскрываются.

### Единая граница завершения RPC

Вся прикладная операция выполняется внутри `GrpcCallExecutor`. Успех вызывает один `onNext` и один `onCompleted`; ошибка вызывает один `onError`. Ошибки request headers закрываются interceptor-ом до передачи управления service.

### Атомарное in-memory хранилище

Операции создания и обновления реализованы атомарно. Конкурентные create одного идентификатора не могут оба завершиться успешно, а неуспешный status transition не изменяет сохранённое отправление.

### Реальные интеграционные gRPC-вызовы

`@QuarkusTest` поднимает gRPC server на тестовом порту. Интеграционные тесты обращаются к нему через настоящий blocking stub; service class напрямую не вызывается. Отдельные unit-тесты проверяют mapper, executor и конкурентные свойства репозитория.

## Структура проекта

```text
src/main/proto/                         protobuf-контракт
src/main/java/dev/ldv/shipment/
├── client/                             blocking client adapter и result types
├── error/                              доменные ошибки и исторический provider
├── grpcmeta/                           headers, context, trailers и error boundary
├── ShipmentTrackerService.java         реализация generated gRPC service
├── ShipmentRepository.java             контракт хранилища
├── InMemoryShipmentRepository.java     потокобезопасная реализация
└── ShipmentStateValidator.java         правила переходов статуса
src/test/java/dev/ldv/shipment/          unit- и integration-тесты
docs/stages/                              задания и критерии приёмки этапов
```

## Запуск и проверка

Полный набор тестов:

```powershell
mvn test
```

Запуск приложения в dev mode:

```powershell
mvn quarkus:dev
```

При обычном запуске gRPC server слушает порт `9000`, в `@QuarkusTest` — `9001`.

## Учебные этапы

1. [Quarkus, protobuf и первый unary RPC](docs/stages/01-bootstrap-unary-rpc.md)
2. [Валидация, status codes и доменные ошибки](docs/stages/02-validation-status-errors.md)
3. [Request/response headers и контекст вызова](docs/stages/03-metadata-headers.md)
4. [Error trailers и единый контракт ошибок](docs/stages/04-error-trailers.md)
5. [Клиентский компонент поверх blocking stub](docs/stages/05-blocking-client.md)
