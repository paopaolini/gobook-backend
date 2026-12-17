# goBook — Backend (DSY1107 Desarrollo Cloud Native I)

Backend de microservicios Spring Boot 4.2.0 / Java 21 con autenticación Amazon Cognito (OAuth 2.0 / OIDC).
Ningún secreto está versionado: las credenciales se cargan desde `.env` (plantilla: `.env.example`).

## Servicios

| Servicio | Puerto | Rol | Evaluación |
|---|---|---|---|
| `gobook-bff` | 8080 | Backend for Frontend | EP1 |
| `gobook-user-service` | 8081 | Usuarios | EP1 |
| `gobook-catalog-service` | 8082 | Catálogo | EP1 |
| `gobook-reading-service` | 8083 | Biblioteca y reseñas; informes asíncronos (perfil `messaging`); eventos Kafka (perfil `kafka`) | EP1, EP3, EP5 |
| `gobook-notification-service` | — | Consumidor RabbitMQ de notificaciones | EP3 |
| `gobook-rabbitmq-admin-service` | 8085 | API REST de administración RabbitMQ (ADMIN) | EP3 |
| `gobook-analytics-service` | — | Consumidor Kafka, estadísticas y DLT | EP5 |
| `gobook-kafka-admin-service` | 8087 | API REST de administración Kafka (ADMIN) | EP5 |

Perfiles de Reading: sin perfil = EP1; `messaging` = EP3; `kafka` = EP5; combinables (`messaging,kafka`).

## Infraestructura (Docker Compose, solo en 127.0.0.1)

| Archivo | Contenido |
|---|---|
| `docker-compose.yml` | PostgreSQL 17 |
| `docker-compose.messaging.yml` | RabbitMQ 4.4.2 (EP3) |
| `docker-compose.rabbitmq-cluster.yml` | Clúster RabbitMQ de 3 nodos (EP5) |
| `docker-compose.kafka.yml` | ZooKeeper, 3 brokers Kafka y Kafbat UI (EP5) |

## Guías de reproducción

- RabbitMQ (EP3): [`MESSAGING-EP3.md`](MESSAGING-EP3.md)
- Kafka (EP5): [`MESSAGING-EP5.md`](MESSAGING-EP5.md)

## Evidencias académicas

- EP3: [`evidencias/EP3/INDICE.md`](evidencias/EP3/INDICE.md)
- EP5: [`evidencias/EP5/INDICE.md`](evidencias/EP5/INDICE.md)

## Pruebas

En cada servicio: `./mvnw test`. Las pruebas de integración usan Testcontainers (RabbitMQ) o EmbeddedKafka;
las de Reading que levantan el contexto completo requieren `POSTGRES_READING_PASSWORD` en el entorno.
