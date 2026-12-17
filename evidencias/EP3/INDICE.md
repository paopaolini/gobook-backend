# Evidencias EP3 — RabbitMQ (DSY1107)

Todas las evidencias provienen de ejecuciones reales del 2026-12-16. No contienen contraseñas, JWT ni
credenciales. Guía de reproducción: [`MESSAGING-EP3.md`](../../MESSAGING-EP3.md).

| Criterio oficial (peso) | Evidencias |
|---|---|
| Configuración centralizada de colas, exchanges y bindings (12%) | `MESSAGING-EP3.md` §2; propiedades `gobook.messaging.*` (`application-messaging.properties`); `02-colas.txt`, `03-exchanges.txt`, `04-bindings.txt` |
| Beans Queue, Exchange y Binding (13%) | Clases `ReportsTopologyConfig` y `NotificationsTopologyConfig`; topología resultante en `02`–`04` (colas quorum, DLX, retry) |
| Separación entre lógica de negocio y configuración (10%) | Paquetes `messaging.config`, `messaging.reports`, `messaging.support` y `service`; `06-pruebas-automatizadas.txt` (pruebas unitarias aisladas) |
| Consumidores con @RabbitListener (15%) | `ReportRequestListener`, `NotificationListener`, listeners DLQ; `02-colas.txt` (consumidores activos); `07-validacion-funcional.md` (B1); `capturas/` |
| Confirmaciones ACK y manejo explícito de errores (20%) | ACK manual, retry con TTL y DLQ: `02-colas.txt` (`.retry`, `.dlq`), `04-bindings.txt`; `06` (`DeliveryFailureHandlerTests` 8/8, `ReportsBrokerIntegrationTests` 5/5); `07` (DLQ) |
| Endpoints REST de administración (13%) | `07-validacion-funcional.md` (B2: GET/POST/DELETE de colas, exchanges y bindings) |
| Servicio dedicado de administración (10%) | `gobook-rabbitmq-admin-service`; `06` (`RabbitAdminSecurityTests` 12/12, `RabbitAdminBrokerIntegrationTests` 7/7, `ApplicationContextStartupTests` 1/1) |
| Validación de parámetros (7%) | DTO con Bean Validation; `06` (`RabbitAdminSecurityTests`, `ResourceNamePolicyTests` 3/3); `07` (403 `PROTECTED_RESOURCE`) |
| Requisitos adicionales: productores/consumidores, DLQ, logs | `07`, `02`; logs en `capturas/` |
| Seguridad (mínimo privilegio) | `05-usuarios-permisos.txt` (solo `gobook_mq_admin` es administrator; `gobook_rabbitadmin_mq` solo `management`) |
| Infraestructura | `01-contenedores.txt` (estado, puertos solo en 127.0.0.1, memoria, sin alarmas, límite 460 MiB) |
| Clúster RabbitMQ de tres nodos (requisito EP5) | [`08-cluster-rabbitmq.txt`](08-cluster-rabbitmq.txt): `rabbit@rmq-1..3` en Disk Nodes y Running Nodes, memoria estable |

**Pendiente documentado:** regresión completa con Testcontainers aplazada tras la entrega por plazo (ver `06-pruebas-automatizadas.txt`).

## Capturas que debe tomar el propietario (`capturas/`) — PENDIENTES al cierre de la entrega

1. Consola RabbitMQ `http://127.0.0.1:15672` → pestaña **Queues and Streams** (vhost `gobook`): las 6 colas quorum con consumidores.
2. Pestaña **Exchanges** (vhost `gobook`): exchanges `gobook.*`.
3. Pestaña **Admin → Users**: usuarios con sus etiquetas (sin contraseñas).
4. Terminal de Reading: líneas del informe procesado y del DLQ.
5. Terminal de Notification: línea de notificación entregada.
6. Terminal con las respuestas HTTP de B2 (201/200/204/403), sin el token.

## Notas de trazabilidad

Ver la cabecera de `06-pruebas-automatizadas.txt`: dos suites se repetirán en la regresión final.
