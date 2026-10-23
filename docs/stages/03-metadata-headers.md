# Stage 3. Request/response headers и контекст вызова

## Предусловие

Stage 2 принят: unary API возвращает согласованные status codes, но ещё не использует custom metadata.

## Цель

Передать correlation id от клиента в request headers, извлечь его server interceptor-ом, безопасно провести через `io.grpc.Context` и вернуть в response headers успешного вызова.

## Краткая теория

Metadata — side channel конкретного RPC. Request headers доступны серверу до request message; response headers должны быть отправлены до первого response message. В grpc-java ключи создаются через `Metadata.Key`, а сквозное поведение обычно реализуют `ClientInterceptor` и `ServerInterceptor`.

`io.grpc.Context` привязан к lifecycle вызова и подходит для передачи request-scoped значения от interceptor-а к service. `ThreadLocal` для этой задачи опасен: выполнение может перейти на другой поток, а очистку легко забыть.

Trailers приходят при закрытии RPC. Пользовательские error trailers будут добавлены только в Stage 4; сейчас response metadata ограничена headers успешного вызова.

## Материалы

- [gRPC metadata guide](https://grpc.io/docs/guides/metadata/)
- [Quarkus: server interceptors](https://quarkus.io/guides/grpc-service-implementation#server-interceptors)
- [Quarkus: client interceptors and headers](https://quarkus.io/guides/grpc-service-consumption#client-interceptors)
- [grpc-java `Metadata`](https://grpc.github.io/grpc-java/javadoc/io/grpc/Metadata.html)
- [grpc-java `ServerInterceptor`](https://grpc.github.io/grpc-java/javadoc/io/grpc/ServerInterceptor.html)
- [grpc-java `Contexts`](https://grpc.github.io/grpc-java/javadoc/io/grpc/Contexts.html)
- [grpc-java `MetadataUtils`](https://grpc.github.io/grpc-java/javadoc/io/grpc/stub/MetadataUtils.html)

## Контракт metadata

Используй один ASCII key:

```text
x-correlation-id
```

Ограничения значения:

- header обязателен для каждого прикладного RPC;
- после `trim()` значение не пустое;
- максимальная длина — 64 символа;
- допустимы только ASCII-буквы, цифры, точка, дефис и underscore: `[A-Za-z0-9._-]+`;
- сервер возвращает ровно это значение в response header успешного RPC.

Проверка header не является аутентификацией.

## Техническое задание

### 1. Общие ключи и контекст

Создай `dev.ldv.shipment.grpcmeta.GrpcMetadata` с единственным экземпляром `Metadata.Key<String>` для `x-correlation-id` и `Context.Key<String>` для текущего correlation id. Не создавай key заново в каждом методе и не храни metadata в repository.

### 2. Server interceptor

Создай `dev.ldv.shipment.grpcmeta.CorrelationIdServerInterceptor` как `@ApplicationScoped` CDI bean, реализующий `ServerInterceptor`, и зарегистрируй его только для `ShipmentTrackerService` через `@RegisterInterceptor`.

Interceptor обязан:

- прочитать `x-correlation-id` из request metadata;
- при отсутствии или нарушении формата закрыть call с `INVALID_ARGUMENT`, description `x-correlation-id header is required` или `x-correlation-id header is invalid`, пустыми custom trailers и не передавать вызов service;
- для валидного значения создать дочерний `Context` и вызвать `Contexts.interceptCall`;
- обернуть `ServerCall` через `ForwardingServerCall.SimpleForwardingServerCall`;
- при `sendHeaders` добавить `x-correlation-id` в response headers до делегирования;
- не добавлять custom trailers и не менять response message.

Correlation response header гарантируется только для успешного RPC. Не пытайся вызвать `sendHeaders` после закрытия ошибочного call: header errors завершаются status, а начиная со Stage 4 — status и error trailers.

Не используй `ThreadLocal`, static mutable state или protobuf-поле для correlation id.

### 3. Доступ из service

Service должен прочитать correlation id из `Context` хотя бы в одном осмысленном месте (например, для структурированного log message). Не добавляй correlation id в `Shipment` и не меняй `.proto`.

Если значение неожиданно отсутствует внутри service, не генерируй новое: это нарушение interceptor-контракта.

### 4. Client-side metadata в тестах

Все существующие интеграционные тесты должны добавлять валидный request header. Используй стандартный client interceptor: `MetadataUtils.newAttachHeadersInterceptor` либо собственный `ClientInterceptor`, подключённый к blocking stub через `withInterceptors`.

Для проверки response headers используй `MetadataUtils.newCaptureMetadataInterceptor` с отдельными `AtomicReference<Metadata>` для headers и trailers. Новый channel вручную поднимать не нужно.

Создай test helper, если это убирает дублирование подготовки stub-а, но не скрывай assertions текущего теста.

## Обязательные тесты

- create с `x-correlation-id = "corr-create-001"` успешен, response header содержит `corr-create-001`;
- get и update с валидным header по-прежнему успешны;
- отсутствие header даёт `INVALID_ARGUMENT` и description `x-correlation-id header is required`;
- пустое значение, значение длиннее 64 символов и значение с пробелом дают `INVALID_ARGUMENT` и description `x-correlation-id header is invalid`;
- после отклонённого вызова repository не меняется;
- два последовательных вызова с разными correlation id возвращают каждый своё значение: контекст не протекает между calls;
- на успешном вызове custom error trailer keys ещё отсутствуют.

## Критерии приёмки

- Request header добавляется client interceptor-ом, а не protobuf-полем.
- Server interceptor валидирует header до service и регистрируется только на `ShipmentTrackerService`.
- Значение передаётся через `io.grpc.Context`, не через `ThreadLocal`.
- Response header отправляется до response message и доступен клиенту.
- Невалидная metadata не вызывает доменную операцию.
- Context не протекает между вызовами.
- `.proto` не изменён, все RPC остаются unary, Mutiny API отсутствует.
- Все старые и новые тесты проходят через blocking stub.

## Самопроверка

```powershell
mvn test
rg "ThreadLocal|io\.smallrye\.mutiny|MutinyShipmentTrackerGrpc" src
git diff --check
```

`ThreadLocal` и Mutiny-паттерны не должны находиться.

## Что передать на ревью

- diff metadata constants, server interceptor, регистрации interceptor-а, service и тестовых helpers/tests;
- вывод `mvn test`;
- объяснение порядка request headers → interceptor → `Context` → service → response headers.
