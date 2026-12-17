# goBook — Mensajería RabbitMQ (EP3)

Guía reproducible de la mensajería asíncrona. Todo corre en local; ningún secreto está en el repositorio.

## 1. Componentes

| Componente | Rol |
|---|---|
| RabbitMQ 4.4.2 (`docker-compose.messaging.yml`) | Broker; imagen fijada por digest; solo `127.0.0.1:5672` y `127.0.0.1:15672`; umbral de memoria absoluto (`infra/rabbitmq/conf.d`) |
| `gobook-reading-service` (perfil `messaging`) | Productor y consumidor del dominio **reports**; productor del dominio **notifications** |
| `gobook-notification-service` | Consumidor del dominio **notifications** (entrega simulada en logs, sin datos sensibles) |

Sin el perfil `messaging`, Reading Service funciona como en EP1 (sin beans AMQP).

## 2. Topología (declarada por cada servicio dueño de su dominio)

| Dominio | Exchange | Cola principal | Reintentos (TTL) | DLX → DLQ |
|---|---|---|---|---|
| reports (Reading) | `gobook.reports` (direct, `report.generate`) | `gobook.reports.generate` (quorum) | `gobook.reports.retry` → `gobook.reports.generate.retry` | `gobook.reports.dlx` → `gobook.reports.generate.dlq` |
| notifications (Notification) | `gobook.notifications` (topic, `notification.#`) | `gobook.notifications.dispatch` (quorum) | `gobook.notifications.retry` → `gobook.notifications.dispatch.retry` | `gobook.notifications.dlx` → `gobook.notifications.dispatch.dlq` |

Colas principales: `x-delivery-limit=10`, `x-overflow=reject-publish`, `x-dead-letter-strategy=at-least-once`. Los nombres están centralizados en `application*.properties` (prefijo `gobook.messaging`) y se exponen como beans `Exchange`, `Queue` y `Binding`.

## 3. Fiabilidad

- Publisher confirms correlacionados + `mandatory` + returns: se distinguen confirmado, NACK, no enrutado, timeout (incierto) y error.
- ACK manual; sin interceptor de reintentos de Spring.
- Error terminal (JSON inválido, tipo no admitido, recurso inexistente) → NACK sin requeue → DLQ.
- Error transitorio → republicación **confirmada** en la cola de reintentos con `x-gobook-attempt + 1` y ACK del original; 1 intento + máx. 3 reintentos; agotados → DLQ. Si la republicación no se confirma → NACK con requeue (acotado por `delivery-limit`).
- Nunca ACK/NACK sobre un canal cerrado. `eventId` (= `messageId`) inmutable entre reintentos.
- Consumidores de DLQ registran el motivo (`x-first-death-reason`) sin el contenido; el informe pasa a `FAILED`.
- Informes: publicación posterior al commit; si no se confirma, estado visible `PUBLISH_FAILED` y reintento con `POST /api/v1/me/reports/{id}/retry` (mismo `eventId`). Generación idempotente (bloqueo de fila y estados terminales).

## 4. Usuarios RabbitMQ (mínimo privilegio, vhost `gobook`)

| Usuario | configure | write | read |
|---|---|---|---|
| `gobook_mq_admin` (`administrator`) | `.*` | `.*` | `.*` |
| `gobook_reading_mq` | `^gobook\.reports(\..+)?$` | `^gobook\.(reports(\..+)?\|notifications)$` | `^gobook\.reports(\..+)?$` |
| `gobook_notification_mq` | `^gobook\.notifications(\..+)?$` | ídem | ídem |
| `gobook_rabbitadmin_mq` (`management`) | `^gobook\.(?!(reports\|notifications)(\.\|$)).+$` | ídem | ídem |

Solo `gobook_mq_admin` tiene `administrator`. `gobook_rabbitadmin_mq` tiene únicamente `management` (consultas HTTP de su vhost; nunca `administrator`, `monitoring` ni `policymaker`); Reading y Notification no tienen etiquetas.

## 5. Reproducción (desde `gobook-backend/`)

Variables requeridas en `.env` (ver `.env.example`; nunca versionado): `RABBITMQ_ADMIN_PASSWORD`, `RABBITMQ_READING_PASSWORD`, `RABBITMQ_NOTIFICATION_PASSWORD`, además de las de PostgreSQL.

```bash
# Broker (solo RabbitMQ; PostgreSQL ya en ejecución)
docker compose -f docker-compose.yml -f docker-compose.messaging.yml up -d --no-deps --pull never --no-build rabbitmq

# Usuarios de aplicación (contraseña solo por stdin; idempotente, sin rotación)
grep -E '^RABBITMQ_READING_PASSWORD=' .env | cut -d= -f2- | docker compose -f docker-compose.yml -f docker-compose.messaging.yml exec -T rabbitmq sh /opt/gobook/rabbitmq-init.sh reading
grep -E '^RABBITMQ_NOTIFICATION_PASSWORD=' .env | cut -d= -f2- | docker compose -f docker-compose.yml -f docker-compose.messaging.yml exec -T rabbitmq sh /opt/gobook/rabbitmq-init.sh notification
```

Servicios (cada uno en su terminal, con las variables exportadas por el propio usuario):

```bash
# Notification Service (declara el dominio notifications)
cd gobook-notification-service && ./mvnw spring-boot:run

# Reading Service con mensajería (además User y Catalog Service en 8081/8082)
cd gobook-reading-service && SPRING_PROFILES_ACTIVE=messaging ./mvnw spring-boot:run
```

Endpoints (JWT de Cognito con scope `gobook-api/access`; el propietario se toma del token):

| Método | Ruta | Resultado |
|---|---|---|
| POST | `/api/v1/me/reports` | 202 `PENDING` (o `PUBLISH_FAILED` si el broker no confirma); 409 si ya hay uno en curso |
| GET | `/api/v1/me/reports` | Últimos 20 informes del usuario |
| GET | `/api/v1/me/reports/{id}` | Informe propio; ajeno → 404 |
| POST | `/api/v1/me/reports/{id}/retry` | Solo `PUBLISH_FAILED`; otro estado → 409 |

Prueba de la DLQ desde la consola (`http://127.0.0.1:15672`, exchange `gobook.reports`, routing key `report.generate`, propiedad `content_type=application/json`, cuerpo `{oops`): el mensaje termina en `gobook.reports.generate.dlq` y el log de Reading muestra `DLQ informes: ... motivo=rejected`.

## 5b. Administración REST de RabbitMQ (`gobook-rabbitmq-admin-service`, puerto 8085)

Requiere JWT con scope `gobook-api/access` y rol **ADMIN** (READER → 403; sin token → 401). Usa su propio usuario de broker `gobook_rabbitadmin_mq` (nunca el administrador general), con permisos `^gobook\.(?!(reports|notifications)(\.|$)).+$`.

```bash
grep -E '^RABBITMQ_ADMIN_SERVICE_PASSWORD=' .env | cut -d= -f2- | docker compose -f docker-compose.yml -f docker-compose.messaging.yml exec -T rabbitmq sh /opt/gobook/rabbitmq-init.sh admin-service
cd gobook-rabbitmq-admin-service && ./mvnw spring-boot:run
```

| Método | Ruta (`/api/v1/admin/rabbitmq`) | Notas |
|---|---|---|
| GET | `/queues` | Colas del vhost `gobook`: nombre, tipo, durable, mensajes, consumidores, `protectedResource` |
| GET | `/exchanges` | Exchanges del vhost (sin el exchange por defecto); `amq.*` y dominios esenciales marcados como protegidos |
| GET | `/bindings` | Bindings explícitos (sin los implícitos del exchange por defecto): origen, destino, tipo, routing key |
| POST | `/queues` `{name,type:classic\|quorum,durable,messageTtlMs,deadLetterExchange}` | 201; existente → 409 |
| GET | `/queues/{name}` | Mensajes y consumidores; 404 si no existe |
| DELETE | `/queues/{name}?ifUnused=true&ifEmpty=true` | Por defecto solo vacías y sin consumidores (en quorum se verifica en la aplicación) |
| POST / DELETE | `/exchanges` `{name,type:direct\|topic\|fanout\|headers,durable}` / `/exchanges/{name}` | Eliminación solo si no tiene bindings (if-unused) → 409 |
| POST | `/bindings` con cuerpo JSON `{exchange,queue,routingKey,headers,match:all\|any}` | 201; valida que ambos existan; exchanges headers con `headers` + `match` |
| DELETE | `/bindings` con **cuerpo JSON** (mismo formato que POST; no admite parámetros en la URL → 400) | 204 |

Ejemplo de eliminación de un binding (el binding se identifica por exchange, cola y routing key, por eso va en el cuerpo):

```bash
curl -s -o /dev/null -w '%{http_code}\n' -X DELETE -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"exchange":"gobook.demo.x","queue":"gobook.demo.queue","routingKey":"demo"}' \
  http://localhost:8085/api/v1/admin/rabbitmq/bindings
```

**Limitación (quorum queues):** RabbitMQ no admite `if-unused`/`if-empty` al eliminar quorum queues (responde 540). El servicio comprueba consumidores y mensajes antes de eliminar, pero esa comprobación **no es atómica**: existe una condición de carrera si llega un mensaje o un consumidor entre la comprobación y el borrado. En colas classic los flags se envían además al broker (atómico). Las pruebas funcionales destructivas se limitan a recursos de demostración (`gobook.demo.*`).

**Listados (GET):** AMQP no permite listar recursos, por lo que se usa la API HTTP de gestión (`RABBITMQ_MANAGEMENT_URL`, por defecto `http://127.0.0.1:15672`) solo con peticiones GET al vhost configurado (`spring.rabbitmq.virtual-host`), con las mismas credenciales del usuario de mínimo privilegio y pidiendo solo las columnas necesarias (`columns=`). Errores: credenciales rechazadas por el broker → 502 `MANAGEMENT_ACCESS_DENIED`; API no disponible → 503 `MANAGEMENT_UNAVAILABLE`; sin detalles internos. Tras actualizar `rabbitmq-init.sh`, volver a ejecutar la inicialización `admin-service` (idempotente) para asignar la etiqueta `management`.

Tres capas: (1) JWT + scope + ADMIN; (2) política de nombres `gobook.*` con prefijos protegidos `gobook.reports` y `gobook.notifications` (403); (3) permisos del broker. Auditoría en el logger `gobook.audit.rabbitmq` con el `sub` del administrador (sin tokens ni credenciales).

## 6. Pruebas automatizadas

```bash
# Unitarias + integración con RabbitMQ real (Testcontainers; imagen por digest y Ryuk 0.14.0 locales)
cd gobook-reading-service && ./mvnw -o test -Dtest='DeliveryFailureHandlerTests,ReportRequestListenerTests,ReportServiceUnitTests,ReportsBrokerIntegrationTests'
cd gobook-notification-service && ./mvnw -o test

# Regresión completa de Reading (requiere POSTGRES_READING_PASSWORD en el entorno)
cd gobook-reading-service && ./mvnw -o test
```

## 7. Deuda técnica temporal (aplazamientos autorizados)

Transactional Outbox (se usa publicación posterior al commit con estado `PUBLISH_FAILED` reintentable); tabla persistente de idempotencia (Notification usa memoria acotada; Reading usa estados terminales y bloqueo de fila); BD propia de Notification; vistas Angular e integración BFF de informes; batería exhaustiva de integración; TLS/SASL en el entorno local aislado; exportación de biblioteca; reenvío manual desde DLQ; clases de soporte AMQP duplicadas entre servicios (sin librería compartida).
