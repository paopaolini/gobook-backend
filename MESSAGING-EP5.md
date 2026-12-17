# goBook — Mensajería con Apache Kafka (EP5)

Guía de reproducción y verificación de la integración Kafka. Complementa `MESSAGING-EP3.md`
(RabbitMQ), que se conserva sin cambios funcionales.

## 1. Componentes

| Componente | Rol | Puerto |
|---|---|---|
| `docker-compose.kafka.yml` | ZooKeeper + 3 brokers (cp-kafka 7.9.11) + Kafbat UI | 2181, 9092–9094, 127.0.0.1:8090 |
| `gobook-reading-service` (perfil `kafka`) | Productor de eventos de biblioteca y reseñas; dueño de los tópicos de negocio | 8083 |
| `gobook-analytics-service` | Consumidor (`@KafkaListener`), estadísticas en memoria, DLT | sin web |
| `gobook-kafka-admin-service` | API REST de administración de tópicos y grupos (Cognito ADMIN) | 8087 |

Perfiles de Reading Service: sin perfil = EP1; `messaging` = EP3; `kafka` = EP5; combinables
(`messaging,kafka`). Sin el perfil `kafka` no se crean productor ni tópicos (prueba
`MessagingProfileIsolationTests`).

## 2. Tópicos

| Tópico | Dueño | Clave | Particiones | RF | min ISR | Retención | cleanup.policy |
|---|---|---|---|---|---|---|---|
| `gobook.reading.events` | Reading | `userId` | 3 | 3 | 2 | 7 días | `delete` |
| `gobook.review.events` | Reading | `reviewId` | 3 | 3 | 2 | 30 días | `compact,delete` |
| `gobook.reading.events.dlt` | Analytics | igual al original | 3 | 3 | broker (2) | broker | broker |
| `gobook.review.events.dlt` | Analytics | igual al original | 3 | 3 | broker (2) | broker | broker |

- Brokers con `auto.create.topics.enable=false`: cada tópico lo declara su dueño (`NewTopic`) desde
  configuración centralizada (`gobook.kafka.*` y `gobook.analytics.*`).
- La clave `userId` garantiza el orden de los eventos de un mismo usuario; `reviewId` permite que la
  compactación conserve el último estado de cada reseña.

## 3. Productor (Reading Service)

- `acks=all`, `enable.idempotence=true`, `retries=5`, `delivery.timeout.ms=30000`.
- Serializers explícitos: clave `StringSerializer`, valor `JacksonJsonSerializer` sin cabeceras de tipo
  (`spring.json.add.type.headers=false`): el contrato es el JSON, no las clases Java.
- Los eventos se publican **después del commit** (`@TransactionalEventListener`): nunca se emite un
  evento de una transacción revertida.
- DTO publicados (`KafkaEventMessages`): solo identificadores, tipo, estado y valoración; sin JWT,
  contenido de reseñas ni datos personales.

## 4. Consumidores (Analytics Service)

| Grupo | Tópico | Concurrencia |
|---|---|---|
| `gobook-analytics-reading` | `gobook.reading.events` | 3 (una por partición) |
| `gobook-analytics-reviews` | `gobook.review.events` | 3 |
| `gobook-analytics-dlt-audit` | ambos `.dlt` | 1 |

- Grupos independientes: cada uno mantiene sus propios offsets; el retraso de uno no afecta al otro.
- `enable-auto-commit=false`, `ack-mode=record`: el offset se confirma tras procesar cada registro.
- Deserialización segura: `ErrorHandlingDeserializer` + `JacksonJsonDeserializer` con tipo por defecto
  por listener y paquetes de confianza restringidos.
- DTO validados con Bean Validation (`ReadingEvent`, `ReviewEvent`).

### Manejo de errores

| Error | Tratamiento |
|---|---|
| Recuperable (excepción genérica) | `DefaultErrorHandler` con `FixedBackOff(1000 ms, 2 reintentos)` y luego DLT |
| Contrato inválido (`InvalidEventException`) | DLT inmediato, sin reintentos |
| Bytes no deserializables | DLT inmediato (los bytes originales se conservan) |

El DLT conserva la partición de origen y las cabeceras `kafka_dlt-*` (tópico, offset y excepción).
El grupo de auditoría registra solo metadatos, nunca el contenido.

## 5. Administración (`gobook-kafka-admin-service`)

Base: `/api/v1/admin/kafka`. Requiere access token de Cognito (no ID token), scope `gobook-api/access`
y grupo `ADMIN`. Cualquier otra ruta se deniega.

| Método | Ruta | Resultado |
|---|---|---|
| GET | `/topics` | Lista (incluye internos, marcados `internal` y `protectedTopic`) |
| POST | `/topics` | 201. DTO: `name` (`gobook.*`), `partitions` 1–12, `replicationFactor` 1–3 (def. 3), `minInsyncReplicas` 1–3 (def. 2), `retentionMs` ≥ 60000, `cleanupPolicy` |
| GET | `/topics/{name}` | Particiones, líder, réplicas, ISR y configuración (cleanup, retención, min ISR) |
| DELETE | `/topics/{name}` | 204; 403 protegido; 404 inexistente; 409 con consumidores activos |
| GET | `/consumer-groups` | Grupos y estado |
| GET | `/consumer-groups/{groupId}` | Miembros, offset confirmado, último offset y lag por partición |

Protecciones (configurables en `gobook.kafka-admin.*`):

- Tópicos de negocio (`gobook.reading.events`, `gobook.review.events`), DLT (sufijo `.dlt`) e internos
  (prefijo `_`, p. ej. `__consumer_offsets`): no se crean ni eliminan desde la API (403).
- Coherencia con el clúster: RF ≤ número de brokers, min ISR ≤ RF, particiones ≤ 12, retención ≤ 30 días.
- Auditoría en el logger `gobook.audit.kafka` con el `sub` del token.
- Errores en Problem Details sin detalles internos del broker.

## 6. Limitaciones conocidas (deuda técnica documentada)

1. **Sin Transactional Outbox.** El evento se publica tras el commit, pero si el proceso termina o Kafka
   no está disponible entre el commit y el envío confirmado, el evento se pierde (queda solo en el log
   `Evento Kafka NO publicado ... eventId=`). La garantía es *at-most-once* desde la base de datos hacia
   Kafka. Solución prevista (ADR-023): tabla outbox en la misma transacción y publicador con reintentos.
2. **Alcance de la idempotencia de Analytics.**
   - Se deduplica por `eventId` en memoria (últimos 50.000 eventos) y por instancia: se pierde al
     reiniciar y no se comparte entre réplicas del servicio.
   - Cubre redeliveries de Kafka (reintentos, rebalanceos), no un reenvío de la aplicación: cada
     publicación genera un `eventId` nuevo.
   - Los agregados también están en memoria; tras un reinicio el grupo continúa desde su offset
     confirmado, por lo que reconstruirlos exige reiniciar los offsets del grupo (`--reset-offsets
     --to-earliest`), limitado por la retención y por la compactación de `gobook.review.events`.
3. **Eliminación no atómica.** La comprobación de consumidores activos antes de eliminar un tópico no es
   atómica: un consumidor puede unirse entre la comprobación y el borrado (igual que en EP3).
4. **Seguridad en el broker.** El clúster no tiene SASL/ACL; se limita a `127.0.0.1` y a la red Docker.
   El mínimo privilegio se aplica en la API de administración, no en el broker.
5. **Pruebas embebidas de 1 nodo.** El quórum KRaft embebido de 3 nodos resultó inestable en el arnés de
   pruebas; RF 3 / min ISR 2 se verifican contra el clúster Docker real (sección 7).

## 7. Validación mínima contra Kafka real

Ejecutar desde `gobook-backend/`, con el clúster Kafka ya levantado y sano.

1. Arrancar Analytics (crea los DLT): `cd gobook-analytics-service && ./mvnw spring-boot:run`
2. Reiniciar Reading con `SPRING_PROFILES_ACTIVE=messaging,kafka` y su entorno habitual (crea los tópicos de negocio).
3. Describir los tópicos de negocio:
   `docker exec gobook-kafka-1 kafka-topics --bootstrap-server kafka-1:29092 --describe --topic gobook.reading.events`
   `docker exec gobook-kafka-1 kafka-topics --bootstrap-server kafka-1:29092 --describe --topic gobook.review.events`
   Esperado: `PartitionCount: 3`, `ReplicationFactor: 3`, `min.insync.replicas=2`, la retención y el
   cleanup.policy de la sección 2, e `Isr` con 3 brokers.
4. Generar eventos desde la aplicación: añadir un libro, cambiar su estado y crear una reseña.
5. Comprobar en el log de Analytics las líneas `Evento de lectura consumido` y `Evento de reseña consumido`.
6. Consultar los grupos:
   `docker exec gobook-kafka-1 kafka-consumer-groups --bootstrap-server kafka-1:29092 --describe --group gobook-analytics-reading`
   `docker exec gobook-kafka-1 kafka-consumer-groups --bootstrap-server kafka-1:29092 --describe --group gobook-analytics-reviews`
7. Prueba de DLT con un mensaje inválido de demostración:
   `echo 'demo-invalid:{"bad":true}' | docker exec -i gobook-kafka-1 kafka-console-producer --bootstrap-server kafka-1:29092 --topic gobook.review.events --property parse.key=true --property key.separator=:`
   Esperado en Analytics: `DLT: topic=gobook.review.events.dlt origen=gobook.review.events ...`
   (excepción de validación o de deserialización; en ambos casos sin reintentos).
8. Arrancar Kafka Admin: `cd gobook-kafka-admin-service && ./mvnw spring-boot:run`
9. Cargar un access token ADMIN sin mostrarlo: `read -rs TOKEN`
10. Llamadas a la API de administración (solo recursos de demostración):
    - `curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $TOKEN" http://localhost:8087/api/v1/admin/kafka/topics` → 200
    - `curl -s -w '\n%{http_code}\n' -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"name":"gobook.demo.topic","partitions":3}' http://localhost:8087/api/v1/admin/kafka/topics` → 201, RF 3 y min ISR 2
    - `curl -s -o /dev/null -w '%{http_code}\n' -X DELETE -H "Authorization: Bearer $TOKEN" http://localhost:8087/api/v1/admin/kafka/topics/gobook.reading.events` → 403
    - `curl -s -w '\n%{http_code}\n' -H "Authorization: Bearer $TOKEN" http://localhost:8087/api/v1/admin/kafka/consumer-groups/gobook-analytics-reading` → 200 con offsets y lag
    - `curl -s -o /dev/null -w '%{http_code}\n' -X DELETE -H "Authorization: Bearer $TOKEN" http://localhost:8087/api/v1/admin/kafka/topics/gobook.demo.topic` → 204
11. Evidencias en Kafbat UI (`http://127.0.0.1:8090`): tópicos, particiones y réplicas, mensajes, DLT y
    grupos de consumidores con lag.
12. Liberar la variable: `unset TOKEN`

## 8. Pruebas automatizadas

| Módulo | Suite | Pruebas |
|---|---|---|
| Reading | `ReadingEventsProducerTests` (EmbeddedKafka) | 4 |
| Reading | `MessagingProfileIsolationTests` (+ aislamiento Kafka) | 2 |
| Analytics | `AnalyticsServiceTests`, `AnalyticsKafkaIntegrationTests` (EmbeddedKafka) | 3 + 1 |
| Kafka Admin | `TopicPolicyTests`, `KafkaAdminSecurityTests` (WebMvc), `KafkaAdminIntegrationTests` (EmbeddedKafka) | 3 + 9 + 3 |
