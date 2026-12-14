-- provider y external_id son opcionales (ediciones sin origen externo),
-- pero deben informarse juntos. UNIQUE(provider, external_id) evita
-- importar dos veces la misma edición externa (PostgreSQL admite varios NULL).
CREATE TABLE editions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    book_id UUID NOT NULL,
    provider VARCHAR(20),
    external_id VARCHAR(255),
    isbn VARCHAR(20),
    publisher VARCHAR(255),
    language VARCHAR(20),
    page_count INTEGER,
    cover_url TEXT,
    publication_date_text VARCHAR(50),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_editions_book FOREIGN KEY (book_id) REFERENCES books (id),
    CONSTRAINT uk_editions_provider_external UNIQUE (provider, external_id),
    CONSTRAINT chk_editions_provider CHECK (provider IS NULL OR provider IN ('OPEN_LIBRARY')),
    CONSTRAINT chk_editions_external_pair CHECK ((provider IS NULL) = (external_id IS NULL)),
    CONSTRAINT chk_editions_page_count CHECK (page_count IS NULL OR page_count > 0)
);

-- Consulta prevista: ediciones de una obra.
CREATE INDEX idx_editions_book_id ON editions (book_id);
