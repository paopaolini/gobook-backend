CREATE TABLE book_external_identifiers (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    book_id UUID NOT NULL,
    provider VARCHAR(20) NOT NULL,
    external_id VARCHAR(255) NOT NULL,
    last_synced_at TIMESTAMPTZ,
    CONSTRAINT fk_book_external_identifiers_book FOREIGN KEY (book_id) REFERENCES books (id),
    CONSTRAINT uk_book_external_identifiers_provider_external UNIQUE (provider, external_id),
    CONSTRAINT chk_book_external_identifiers_provider CHECK (provider IN ('OPEN_LIBRARY'))
);

-- Consulta prevista: identificadores de una obra.
CREATE INDEX idx_book_external_identifiers_book_id ON book_external_identifiers (book_id);
