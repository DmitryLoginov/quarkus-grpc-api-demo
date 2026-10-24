# Stage 2. Валидация, status codes и доменные ошибки

## Предусловие

Stage 1 принят: приложение запускается, а `CreateShipment` вызывается через blocking stub.

## Цель

Расширить unary API чтением и сменой статуса отправления, отделить доменные правила от transport-слоя и вернуть клиенту осмысленные gRPC status codes.

## Краткая теория

Каждый gRPC-вызов завершается `Status`: `OK` либо кодом ошибки с необязательным description. Blocking stub превращает неуспешный status в `StatusRuntimeException`. Код должен описывать класс ошибки, а description — безопасно помогать человеку; Java exception и stack trace через границу API не передаются.

В этом проекте:

- `INVALID_ARGUMENT` означает, что запрос некорректен независимо от состояния сервера;
- `NOT_FOUND` — запрошенного отправления нет;
- `ALREADY_EXISTS` — создание конфликтует с существующим идентификатором;
- `FAILED_PRECONDITION` — запрос сам по себе корректен, но запрещён текущим состоянием отправления.

Trailers пока не добавляются: они являются темой Stage 4.

## Материалы

- [gRPC status codes](https://grpc.io/docs/guides/status-codes/)
- [gRPC error handling](https://grpc.io/docs/guides/error/)
- [grpc-java `Status`](https://grpc.github.io/grpc-java/javadoc/io/grpc/Status.html)
- [grpc-java `StatusRuntimeException`](https://grpc.github.io/grpc-java/javadoc/io/grpc/StatusRuntimeException.html)
- [Quarkus: custom exception handling](https://quarkus.io/guides/grpc-service-consumption#custom-exception-handling)

## Техническое задание

### 1. Расширение контракта

В `shipment_tracker.proto` добавь два unary RPC:

```proto
rpc GetShipment(GetShipmentRequest) returns (Shipment);
rpc UpdateShipmentStatus(UpdateShipmentStatusRequest) returns (Shipment);
```

Новые messages:

| Message | Поля |
|---|---|
| `GetShipmentRequest` | `string shipment_id = 1` |
| `UpdateShipmentStatusRequest` | `string shipment_id = 1`, `ShipmentStatus new_status = 2` |

Существующие номера полей и значения enum не меняй.

### 2. Доменные правила

- `shipment_id` после `trim()` не должен быть пустым для всех операций.
- `destination` после `trim()` не должен быть пустым при создании.
- Идентификатор уникален; повторное создание запрещено.
- Допустимые переходы: `CREATED -> IN_TRANSIT -> DELIVERED`.
- `SHIPMENT_STATUS_UNSPECIFIED`, переход в тот же статус, обратный переход и пропуск промежуточного статуса запрещены.
- Успешный update возвращает и сохраняет новую версию `Shipment`, не меняя `shipment_id` и `destination`.

Выбери один стабильный подход к пробелам: либо сохраняй исходное непустое значение, либо сохраняй trimmed value. Зафиксируй выбор тестом и используй одинаково для id и destination.

### 3. Ошибки и преобразование в gRPC status

Доменные ситуации не должны зависеть от `StreamObserver`. Введи небольшие domain exceptions либо один тип с категорией и централизованное сопоставление с `io.grpc.Status`.

Зафиксируй следующее внешнее поведение:

| Ситуация | Status code | Description |
|---|---|---|
| пустой `shipment_id` | `INVALID_ARGUMENT` | `shipment_id must not be blank` |
| пустой `destination` | `INVALID_ARGUMENT` | `destination must not be blank` |
| `new_status == SHIPMENT_STATUS_UNSPECIFIED` | `INVALID_ARGUMENT` | `new_status must be specified` |
| отправление отсутствует | `NOT_FOUND` | `Shipment <id> not found` |
| идентификатор уже существует | `ALREADY_EXISTS` | `Shipment <id> already exists` |
| запрещённый переход | `FAILED_PRECONDITION` | `Cannot change shipment <id> status from <old> to <new>` |

Ожидаемую ошибку заверши через `responseObserver.onError(status.asRuntimeException())`. После `onError` нельзя вызывать `onNext` или `onCompleted`. Не отправляй имя Java exception, stack trace или внутреннее состояние.

### 4. Хранилище и сервис

Расширь `ShipmentRepository` атомарными операциями создания, поиска и обновления. Два конкурентных create с одним id не должны оба завершиться успешно. Service class остаётся transport adapter-ом: валидирует/делегирует доменную операцию, строит protobuf response и завершает `StreamObserver`.

Выдели очистку repository для изоляции тестов или используй уникальные id в каждом тесте. Тесты не должны зависеть от порядка запуска.

## Обязательные тесты

Проверки внешнего gRPC-контракта выполняются через blocking stub. Исключение —
многопоточные проверки атомарности repository: они обращаются напрямую к одному
экземпляру repository, потому что один event-loop может последовательно обработать
даже одновременно отправленные RPC и тем самым не создать конкуренцию внутри
хранилища.

### Успешные сценарии

- создание и последующий `GetShipment` возвращают одинаковые данные;
- переход `CREATED -> IN_TRANSIT` успешен;
- цепочка `CREATED -> IN_TRANSIT -> DELIVERED` успешна.

### Ошибочные сценарии

- blank id при create даёт `INVALID_ARGUMENT` и точный description;
- blank destination даёт `INVALID_ARGUMENT`;
- `SHIPMENT_STATUS_UNSPECIFIED` даёт `INVALID_ARGUMENT`;
- get неизвестного id даёт `NOT_FOUND`;
- update неизвестного id даёт `NOT_FOUND`;
- повторный create даёт `ALREADY_EXISTS`;
- два конкурентных create одного id дают ровно один успешный ответ и один `ALREADY_EXISTS`;
- два одновременно начатых update одного отправления из `CREATED` в `IN_TRANSIT` дают ровно один успех и один `FAILED_PRECONDITION`; итоговый статус — `IN_TRANSIT`;
- `CREATED -> DELIVERED` даёт `FAILED_PRECONDITION` и не меняет сохранённый статус;
- `DELIVERED -> IN_TRANSIT` даёт `FAILED_PRECONDITION`;
- после любой ошибки следующий корректный RPC всё ещё работает.

### Атомарность repository

Добавь отдельные многопоточные тесты одного экземпляра repository:

- два потока синхронно начинают create одного id; ровно один вызов создаёт запись,
  второй обнаруживает существующую запись, а в repository остаётся одно отправление;
- два потока синхронно начинают одинаковый update одной записи из `CREATED` в
  `IN_TRANSIT`; проверка текущего статуса и запись нового выполняются как одна
  атомарная операция, поэтому ровно один update успешен, а второй видит уже
  изменённое состояние;
- старт потоков координируется через `CountDownLatch`, `CyclicBarrier` или
  `Phaser`, а завершение ограничено timeout; `Thread.sleep` не используется как
  средство синхронизации.

Эти тесты проверяют конкурентное свойство хранилища напрямую и поэтому не обязаны
использовать gRPC stub. Интеграционные тесты с blocking stub сохраняются и проверяют
публичные status codes, descriptions и итоговое состояние, но сами по себе не
считаются доказательством одновременного выполнения repository-операций.

В тестах извлекай `StatusRuntimeException#getStatus()`, проверяй `Status.Code` и description. На этом этапе не проверяй custom trailers.

## Критерии приёмки

- Все три RPC остаются unary и вызываются через blocking stub.
- Каждая ситуация из таблицы имеет точный status code и безопасный description.
- Ошибочный переход не изменяет хранилище.
- Repository обеспечивает атомарную уникальность id; это подтверждено прямым
  многопоточным тестом с синхронизированным стартом.
- Проверка и применение status transition выполняются атомарно: конкурентные
  одинаковые update не могут оба завершиться успешно; это подтверждено прямым
  многопоточным тестом repository.
- Тесты независимы от порядка выполнения.
- Ошибка одного вызова не ломает channel и последующие вызовы.
- Service не раскрывает stack traces и не использует Mutiny API.
- `mvn test` проходит.

## Самопроверка

```powershell
mvn test
rg "io\.smallrye\.mutiny|MutinyShipmentTrackerGrpc" src
rg "rpc\s+\w+\s*\(\s*stream|returns\s*\(\s*stream" src/main/proto
git diff --check
```

## Что передать на ревью

- diff protobuf-контракта, repository, доменных ошибок/mapper-а, service и тестов;
- вывод `mvn test`;
- краткое описание того, где проходит граница между доменной ошибкой и gRPC status.
