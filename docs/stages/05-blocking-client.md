# Stage 5. Клиентский компонент поверх blocking stub

## Предусловие

Stage 4 принят: server API имеет единый контракт status/description/error trailers.

## Цель

Собрать тонкий Java-компонент, который скрывает повторяющуюся механику blocking stub: добавляет request header, выполняет unary RPC и преобразует `StatusRuntimeException` в типизированный клиентский результат без потери status и trailers.

## Краткая теория

Generated blocking stub неизменяем: методы `withInterceptors`, `withDeadline` и другие возвращают новый stub. Поэтому безопасно один раз создать базовый stub из injected `Channel` и создавать производный stub для конкретного вызова с его metadata.

Transport exception удобен у границы gRPC, но протаскивать его по прикладному клиентскому коду необязательно. Тонкий adapter может представить два исхода — success и failure — сохранив все части публичного error contract. При этом adapter не должен повторять server validation или угадывать результат: источником истины остаётся RPC.

## Материалы

- [Quarkus: blocking stub](https://quarkus.io/guides/grpc-service-consumption#blocking-stub)
- [Quarkus: gRPC headers](https://quarkus.io/guides/grpc-service-consumption#grpc-headers)
- [grpc-java generated-code reference](https://grpc.io/docs/languages/java/generated-code/)
- [grpc-java `AbstractStub`](https://grpc.github.io/grpc-java/javadoc/io/grpc/stub/AbstractStub.html)
- [grpc-java `MetadataUtils`](https://grpc.github.io/grpc-java/javadoc/io/grpc/stub/MetadataUtils.html)

## Техническое задание

### 1. Тип результата

Создай sealed interface `dev.ldv.shipment.client.ShipmentClientResult` с двумя вложенными records:

```java
record Success(Shipment shipment) implements ShipmentClientResult

record Failure(
        Status.Code statusCode,
        String description,
        String errorCode,
        String errorId) implements ShipmentClientResult
```

Поля `Failure` переносят значения server contract без переименования или повторного сопоставления. Если удалённый/несовместимый сервер не прислал custom trailer, `errorCode` и `errorId` могут быть `null`; adapter не должен падать вторичной ошибкой.

### 2. Клиентский компонент

Создай `@ApplicationScoped` класс `dev.ldv.shipment.client.ShipmentTrackerClient`. Инжектируй `io.grpc.Channel` через `@GrpcClient("shipment-tracker")` и создай базовый `ShipmentTrackerGrpc.ShipmentTrackerBlockingStub` через `ShipmentTrackerGrpc.newBlockingStub(channel)`.

Публичный API:

```java
ShipmentClientResult createShipment(String correlationId, String shipmentId, String destination)

ShipmentClientResult getShipment(String correlationId, String shipmentId)

ShipmentClientResult updateShipmentStatus(
        String correlationId,
        String shipmentId,
        ShipmentStatus newStatus)
```

Каждый метод обязан:

1. создать новые request `Metadata` и положить переданный `correlationId` в `x-correlation-id`;
2. получить производный blocking stub через client interceptor, не мутируя и не заменяя общий base stub;
3. выполнить соответствующий unary RPC;
4. вернуть `Success` с protobuf `Shipment`;
5. поймать только `StatusRuntimeException` от RPC и вернуть `Failure` со status code, description, `x-error-code`, `x-error-id`;
6. не делать retry, logging чувствительных данных, client-side validation или преобразование в Mutiny.

Общую механику одного вызова разрешено вынести в private generic helper, если публичные методы и читаемость сохраняются.

### 3. Тесты компонента

Создай `src/test/java/dev/ldv/shipment/client/ShipmentTrackerClientTest.java` как `@QuarkusTest` и тестируй компонент через CDI. Это по-прежнему настоящий вызов к поднятому gRPC server; mock blocking stub не используется.

Обязательные сценарии:

- `createShipment` возвращает `Success`, а `Shipment` содержит переданные поля и `CREATED`;
- `getShipment` после create возвращает `Success` с тем же отправлением;
- последовательные update возвращают `IN_TRANSIT`, затем `DELIVERED`;
- get неизвестного id возвращает `Failure(NOT_FOUND, "Shipment <id> not found", "SHIPMENT_NOT_FOUND", <uuid>)`;
- duplicate create возвращает `Failure` с `ALREADY_EXISTS` и `SHIPMENT_ALREADY_EXISTS`;
- invalid transition возвращает `FAILED_PRECONDITION` и `INVALID_STATUS_TRANSITION`;
- invalid correlation id возвращает `INVALID_ARGUMENT` и `INVALID_CORRELATION_ID`;
- все error id валидны как UUID;
- после `Failure` тот же injected client выполняет успешный вызов;
- два вызова с разными correlation id не влияют друг на друга.

Существующие низкоуровневые integration tests blocking stub не удаляй: они проверяют transport contract, тогда как новые тесты проверяют adapter contract.

## Критерии приёмки

- Компонент использует generated blocking stub и стандартный client interceptor.
- Для каждого вызова создаются отдельные metadata и derived stub.
- `Success` и `Failure` различаются типами; клиенту не нужно ловить ожидаемые `StatusRuntimeException`.
- `Failure` без потерь сохраняет status, description и оба custom trailer values.
- Отсутствующие trailers не приводят к `NullPointerException`.
- Клиент не дублирует server validation, не делает retry и не использует Mutiny.
- Новые тесты проходят через реальный Quarkus gRPC server.
- Все тесты предыдущих этапов остаются зелёными.

## Самопроверка

```powershell
mvn test
rg "io\.smallrye\.mutiny|MutinyShipmentTrackerGrpc" src
rg "ManagedChannelBuilder|retry" src/main/java/dev/ldv/shipment/client
git diff --check
```

Клиент использует управляемый Quarkus stub, поэтому вручную создавать `ManagedChannel` не требуется.

## Что передать на ревью

- diff `ShipmentClientResult`, `ShipmentTrackerClient` и тестов;
- вывод `mvn test`;
- пояснение, почему base stub можно безопасно переиспользовать, а metadata и derived stub создаются на вызов;
- подтверждение, что существующие transport-level tests не удалены.
