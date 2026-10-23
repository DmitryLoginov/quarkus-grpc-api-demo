# Учебный маршрут: Quarkus + unary gRPC

Проект строится последовательно: каждый этап расширяет рабочее приложение, а после реализации проходит отдельное ревью.

1. [Stage 1 — Quarkus, protobuf и первый unary RPC](stages/01-bootstrap-unary-rpc.md)
2. [Stage 2 — валидация, status codes и доменные ошибки](stages/02-validation-status-errors.md)
3. [Stage 3 — request/response headers и контекст вызова](stages/03-metadata-headers.md)
4. [Stage 4 — error trailers и единый контракт ошибок](stages/04-error-trailers.md)
5. [Stage 5 — клиентский компонент поверх blocking stub](stages/05-blocking-client.md)

Общий дизайн находится в [design-документе](superpowers/specs/2026-10-23-shipment-tracker-grpc-learning-design.md), а рабочий план — в [implementation plan](superpowers/plans/2026-10-23-shipment-tracker-grpc-learning.md).

Начинай со Stage 1. После выполнения передай изменения на ревью и не переходи к следующему этапу, пока текущий не принят.
