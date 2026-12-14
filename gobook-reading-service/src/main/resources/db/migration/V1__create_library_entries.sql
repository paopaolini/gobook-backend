-- user_id, book_id y edition_id son referencias LÓGICAS a otros servicios
-- (gobook_users y gobook_catalog): no se crean claves foráneas entre bases.
CREATE TABLE library_entries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    book_id UUID NOT NULL,
    edition_id UUID,
    status VARCHAR(20) NOT NULL,
    added_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    CONSTRAINT uk_library_entries_user_book UNIQUE (user_id, book_id),
    CONSTRAINT chk_library_entries_status
        CHECK (status IN ('WANT_TO_READ', 'READING', 'COMPLETED', 'PAUSED', 'ABANDONED'))
);

-- Consulta prevista: biblioteca de un usuario filtrada por estado.
-- (La consulta solo por user_id queda cubierta por uk_library_entries_user_book.)
CREATE INDEX idx_library_entries_user_status ON library_entries (user_id, status);
