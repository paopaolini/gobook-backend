-- Géneros iniciales administrados por goBook (Sprint 5).
-- Los subjects de Open Library NO se convierten automáticamente en géneros.
-- ON CONFLICT evita fallar si algún género ya fue creado manualmente.
INSERT INTO genres (name, description) VALUES
    ('Ficción', NULL),
    ('Fantasía', NULL),
    ('Ciencia ficción', NULL),
    ('Romance', NULL),
    ('Misterio', NULL),
    ('Terror', NULL),
    ('Aventura', NULL),
    ('Historia', NULL),
    ('Biografía', NULL),
    ('Poesía', NULL),
    ('Ensayo', NULL),
    ('Desarrollo personal', NULL)
ON CONFLICT ON CONSTRAINT uk_genres_name DO NOTHING;
