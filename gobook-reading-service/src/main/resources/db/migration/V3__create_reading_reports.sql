-- EP3: informes de lectura asíncronos (RabbitMQ).
-- user_id es una referencia LÓGICA a User Service: sin FK.
-- event_id identifica de forma inmutable la solicitud publicada (republicaciones incluidas).
CREATE TABLE reading_reports (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    event_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL,
    total_books INTEGER,
    want_to_read_books INTEGER,
    reading_books INTEGER,
    completed_books INTEGER,
    reviews_count INTEGER,
    average_rating NUMERIC(3, 1),
    failure_reason VARCHAR(200),
    requested_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    CONSTRAINT uk_reading_reports_event UNIQUE (event_id),
    CONSTRAINT chk_reading_reports_status
        CHECK (status IN ('PENDING', 'PUBLISH_FAILED', 'COMPLETED', 'FAILED'))
);

-- Consulta prevista: informes de un usuario, más recientes primero.
CREATE INDEX idx_reading_reports_user ON reading_reports (user_id, requested_at DESC);

-- Un único informe en curso por usuario, también ante solicitudes concurrentes.
CREATE UNIQUE INDEX uk_reading_reports_user_in_progress ON reading_reports (user_id)
    WHERE status IN ('PENDING', 'PUBLISH_FAILED');
