# Stage 4. Error trailers и единый контракт ошибок

## Предусловие

Stage 3 принят: каждый прикладной RPC требует correlation id и возвращает его в response headers успешного вызова.

## Цель

Дополнить все прикладные ошибки стабильными машиночитаемыми trailers и централизовать построение ошибочного gRPC-ответа, не раскрывая технические детали.

## Краткая теория

Trailers отправляются сервером при закрытии RPC. В них всегда передаётся итоговый gRPC status на уровне протокола; приложение может добавить custom metadata. Для blocking stub ошибка приходит как `StatusRuntimeException`: status читается через `getStatus()`, custom trailers — через `getTrailers()`.

Status code отвечает на вопрос «какой класс ошибки произошёл», а прикладной error code — «какая именно известная ошибка домена». Error id связывает безопасный ответ клиенту с server-side diagnostics. Не следует помещать в trailers stack trace, имя exception или чувствительные данные.

По согласованному дизайну custom trailers используются только при ошибках. Успешный вызов завершается стандартным `OK`, а прикладные данные успеха находятся в response message и response headers.

## Материалы

- [gRPC metadata: trailers](https://grpc.io/docs/guides/metadata/#trailers)
- [gRPC status codes](https://grpc.io/docs/guides/status-codes/)
- [grpc-java `Status#asRuntimeException(Metadata)`](https://grpc.github.io/grpc-java/javadoc/io/grpc/Status.html)
- [grpc-java `StatusRuntimeException#getTrailers`](https://grpc.github.io/grpc-java/javadoc/io/grpc/StatusRuntimeException.html)
- [grpc-java `ServerCall#close`](https://grpc.github.io/grpc-java/javadoc/io/grpc/ServerCall.html)

## Контракт trailers

Объяви два ASCII metadata keys в `GrpcMetadata`:

```text
x-error-code
x-error-id
```

- `x-error-code` — стабильное значение из таблицы ниже;
- `x-error-id` — новый UUID для каждого неуспешного RPC в каноническом строковом формате;
- оба key обязательны для каждой прикладной ошибки, включая ошибку request header;
- custom error keys отсутствуют при успешном RPC.

| Ситуация | `x-error-code` |
|---|---|
| blank `shipment_id` | `INVALID_SHIPMENT_ID` |
| blank `destination` | `INVALID_DESTINATION` |
| unspecified status | `INVALID_STATUS` |
| shipment not found | `SHIPMENT_NOT_FOUND` |
| duplicate id | `SHIPMENT_ALREADY_EXISTS` |
| invalid transition | `INVALID_STATUS_TRANSITION` |
| missing/invalid correlation header | `INVALID_CORRELATION_ID` |
| неожиданная внутренняя ошибка | `INTERNAL_ERROR` |

Status codes и descriptions из Stage 2 и Stage 3 сохраняются без изменений. Для неожиданной ошибки внешний контракт: `INTERNAL`, description `Internal server error`, `x-error-code = INTERNAL_ERROR`.

## Техническое задание

### 1. Единая фабрика ошибок

Создай `dev.ldv.shipment.grpcmeta.GrpcErrorMapper`. Он должен:

- сопоставлять известную domain exception с `Status` и `x-error-code`;
- создавать новые `Metadata` и UUID error id для каждого вызова;
- возвращать `StatusRuntimeException` через `status.asRuntimeException(trailers)` для ошибок service-методов;
- предоставлять способ закрыть `ServerCall` тем же контрактом для ошибок, найденных server interceptor-ом;
- преобразовывать неизвестный `Throwable` в безопасный `INTERNAL`, не включая `Throwable#getMessage()` в ответ.

Не переиспользуй mutable `Metadata` между вызовами. Константами являются keys и error-code values, но не объект trailers.

### 2. Сервис и interceptor

Убери разрозненное построение `StatusRuntimeException` из service. Все ожидаемые ошибки проходят через `GrpcErrorMapper`, затем передаются в `responseObserver.onError`.

`CorrelationIdServerInterceptor` использует тот же mapper для missing/invalid header и закрывает `ServerCall` с trailers. После закрытия он не вызывает следующий handler.

Создай `dev.ldv.shipment.grpcmeta.GrpcCallExecutor` с generic-операцией, принимающей `StreamObserver<T>` и `Supplier<T>`. Каждый unary-метод `ShipmentTrackerService` обязан выполнять всю валидацию, repository operation и построение response внутри этого boundary. Executor перехватывает ожидаемые и неожиданные ошибки, передаёт их в `GrpcErrorMapper` и гарантирует взаимоисключающие исходы:

- успех: один `onNext`, затем один `onCompleted`;
- ошибка: один `onError`, без `onNext`/`onCompleted` после него.

Неизвестная ошибка должна пройти через этот boundary в настоящем RPC, а не только в unit test mapper-а.

После передачи `Metadata` в `responseObserver.onError(status.asRuntimeException(metadata))`, `ServerCall.close` или `sendHeaders` не читай и не изменяй тот же объект: `Metadata` не thread-safe, а ownership уже передан transport-слою.

### 3. Клиентская проверка

Для service errors извлекай trailers непосредственно из `StatusRuntimeException`. Для metadata errors, закрытых interceptor-ом, используй тот же способ либо capture interceptor. Проверяй значения по key, а не строковое представление всего `Metadata`.

Для успешного RPC capture interceptor должен показать отсутствие `x-error-code` и `x-error-id`. Не добавляй пользовательские success trailers.

## Обязательные тесты

- каждая ошибка Stage 2 сохраняет прежние status/description и получает соответствующий `x-error-code`;
- missing и invalid correlation id дают `INVALID_CORRELATION_ID`;
- `x-error-id` существует и разбирается через `UUID.fromString`;
- два ошибочных RPC получают разные `x-error-id`;
- успешный create имеет correlation response header, но не имеет `x-error-code`/`x-error-id` в trailers;
- unit test mapper-а для неизвестного `RuntimeException("database password: secret")` возвращает `INTERNAL`, description `Internal server error`, `INTERNAL_ERROR`, валидный UUID и нигде не раскрывает исходное сообщение;
- отдельный `@QuarkusTest` подменяет `ShipmentRepository` через `@InjectMock`, заставляет repository operation выбросить `RuntimeException("database password: secret")` и проверяет через настоящий blocking stub `INTERNAL`, безопасное description и оба trailers; для этого добавь test dependency `io.quarkus:quarkus-junit5-mockito`;
- после ошибочного RPC следующий корректный RPC успешен.

## Критерии приёмки

- Все прикладные ошибки содержат оба обязательных custom trailer-а.
- Error codes стабильны и точно соответствуют таблице.
- Error id уникален на вызов и имеет UUID-формат.
- Status codes/descriptions предыдущих этапов не регрессировали.
- Неизвестные исключения не раскрывают message, class name или stack trace клиенту.
- Успешные RPC не содержат custom error trailers.
- Нет shared mutable `Metadata` и повторного завершения `StreamObserver`.
- Все тесты проходят; API остаётся unary и не использует Mutiny.

## Самопроверка

```powershell
mvn test
rg "new\s+(io\.grpc\.)?Metadata\s*\(" src/main/java
rg "printStackTrace|io\.smallrye\.mutiny|MutinyShipmentTrackerGrpc" src
git diff --check
```

Это вспомогательный поиск. На ревью проверь все места создания и хранения `Metadata`, включая фабрики и fully-qualified constructors: mutable instance должен принадлежать одному вызову.

## Что передать на ревью

- diff metadata contract, mapper-а, server interceptor-а, service и тестов;
- вывод `mvn test`;
- таблицу фактического соответствия domain error → status → description → error code;
- пояснение, почему custom trailers отсутствуют на успешном RPC.
