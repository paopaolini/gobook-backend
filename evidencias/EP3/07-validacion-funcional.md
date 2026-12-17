# EP3 — Validación funcional contra RabbitMQ real

Origen: validaciones manuales ejecutadas por el propietario del proyecto el 2026-12-16 con un access token
ADMIN real de Cognito (el token no se registra). Resultados transcritos de su informe; las capturas de
pantalla correspondientes están en `capturas/`.

## B1 — Informes asíncronos y notificaciones (Reading → RabbitMQ → Notification)

| Paso | Resultado informado |
|---|---|
| `POST /api/v1/me/reports` | 202 `PENDING` |
| Procesamiento por el consumidor (`@RabbitListener`, ACK manual) | Estado final `COMPLETED` |
| Evento `REPORT_COMPLETED` en `gobook.notifications` | Notificación entregada por Notification Service |
| Mensaje inválido publicado en `gobook.reports` (`{oops`) | Termina en `gobook.reports.generate.dlq`; log `DLQ informes: ... motivo=rejected` |

## B2 — `gobook-rabbitmq-admin-service` (puerto 8085)

| Operación | HTTP |
|---|---|
| Arranque del servicio | Correcto |
| Autenticación Cognito con rol ADMIN | Satisfactoria |
| `GET /queues`, `GET /exchanges`, `GET /bindings` | 200 |
| `POST /queues`, `POST /exchanges`, `POST /bindings` (recursos `gobook.demo.*`) | 201 |
| `GET /queues/{name}` | 200 |
| `DELETE /bindings` (cuerpo JSON), `DELETE /exchanges/{name}`, `DELETE /queues/{name}` | 204 |
| `POST /queues` con `gobook.reports.security-test` | 403 `PROTECTED_RESOURCE` |

Estado posterior: seis colas originales preservadas, cero mensajes pendientes, cuatro consumidores activos y
sin recursos de demostración residuales (coincide con `02-colas.txt`, capturado a las 21:05).

Observación documentada: `DELETE /bindings` requiere cuerpo JSON; con parámetros en la URL responde 400
(ver `MESSAGING-EP3.md` §5b).
