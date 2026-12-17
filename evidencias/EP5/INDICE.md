# Evidencias EP5 — Apache Kafka (DSY1107)

Todas las evidencias provienen de ejecuciones reales del 2026-12-16 contra el clúster Docker de 3 brokers
(ZooKeeper + `gobook-kafka-1/2/3`) y de pruebas automatizadas. No contienen contraseñas, JWT ni credenciales.
Guía de reproducción: [`MESSAGING-EP5.md`](../../MESSAGING-EP5.md).

| Criterio oficial (peso) | Evidencias |
|---|---|
| Configuración del cliente Kafka (12%) | `application-kafka.properties` (Reading) y `application.properties` (Analytics): `acks=all`, idempotencia, `gobook.kafka.*`; `04-configuracion-topicos.txt` |
| Productores y consumidores en dos tópicos con DTO (12%) | `03-topicos.txt` (`gobook.reading.events`, `gobook.review.events`); DTO `KafkaEventMessages` y `ReadingEvent`/`ReviewEvent` validados; `08-validacion-funcional.md` |
| Microservicio administrador (6%) | `gobook-kafka-admin-service`; `06-pruebas-automatizadas.txt` (15/15); `08` (HTTP) |
| Productores y serializers (14%) | `ReadingEventsProducer` + `JacksonJsonSerializer` sin cabeceras de tipo; `06` (`ReadingEventsProducerTests` 4/4) |
| Consumidores con @KafkaListener (14%) | `AnalyticsListeners`; `05-grupos-consumidores.txt` (3 consumidores por grupo); `06` (`AnalyticsKafkaIntegrationTests`) |
| Manejo de errores (12%) | `DefaultErrorHandler` + `FixedBackOff` + DLT; `03` (tópicos `.dlt` RF 3); `07-logs-dlt-pruebas.txt`; [`09-dlt-cluster.txt`](09-dlt-cluster.txt) (DLT en el clúster real: `InvalidEventException`) |
| Retención, cleanup policy, particiones y replicación (12%) | `03-topicos.txt` (3 particiones, RF 3, ISR 3/3, líderes repartidos); `04` (retención 7 y 30 días, `delete` / `compact,delete`, min ISR 2); `02-cluster-brokers.txt` (`[1, 2, 3]`) |
| Flujo real extremo a extremo (Angular → Reading → Kafka → Analytics) | [`05b-grupos-tras-eventos.txt`](05b-grupos-tras-eventos.txt): 4 eventos de biblioteca (`LIBRARY_ENTRY_ADDED`, `READING_STATUS_CHANGED`) en una sola partición por clave `userId` y 1 `REVIEW_CREATED`; CURRENT-OFFSET = LOG-END-OFFSET, **lag 0** en ambos grupos |
| Consumer groups (12%) | [`05b-grupos-tras-eventos.txt`](05b-grupos-tras-eventos.txt) (offsets y lag reales); `05-grupos-consumidores.txt`: `gobook-analytics-reading`, `gobook-analytics-reviews` (independientes) y `gobook-analytics-dlt-audit` |
| Administración replicable de tópicos y grupos (6%) | Definiciones `NewTopic` en código; `08` (API admin: crear, describir, eliminar, grupos y lag) |
| Clúster RabbitMQ de tres nodos | [`../EP3/08-cluster-rabbitmq.txt`](../EP3/08-cluster-rabbitmq.txt) |
| Kafka con ZooKeeper, brokers y Kafka UI | [`../EP3/01-contenedores.txt`](../EP3/01-contenedores.txt) (5 contenedores Kafka sanos, puertos solo en 127.0.0.1); `capturas/` |
| Conservar integración RabbitMQ de EP3 | `../EP3/` completo |

## Pendiente de la validación funcional del propietario

- **PENDIENTE (no realizado al cierre):** `08-http-kafka-admin.txt`, resultados HTTP reales de Kafka Admin contra el clúster. Las referencias a `08` en la tabla corresponden a esta evidencia pendiente; la API está cubierta por pruebas automatizadas (`06`, 15/15).
- **PENDIENTE (no realizado al cierre):** capturas de pantalla (`capturas/`).
- Eventos reales desde Angular: **completado** (`05b-grupos-tras-eventos.txt`).

## Capturas que debe tomar el propietario (`capturas/`)

1. Kafbat UI `http://127.0.0.1:8090` → **Brokers**: los 3 brokers en línea.
2. **Topics** → `gobook.reading.events` → pestaña **Overview** (particiones, réplicas, ISR) y **Settings** (retención, cleanup, min ISR).
3. **Topics** → `gobook.reading.events` → **Messages**: un evento JSON real.
4. **Topics** → `gobook.review.events.dlt` → **Messages**: el mensaje inválido con cabeceras `kafka_dlt-*`.
5. **Consumers**: los 3 grupos con su lag.
6. Terminales de Reading (`Evento Kafka publicado`) y Analytics (`Evento ... consumido`, `DLT:`).
7. Terminal con las respuestas HTTP de Kafka Admin (201/200/403/204), sin el token.
