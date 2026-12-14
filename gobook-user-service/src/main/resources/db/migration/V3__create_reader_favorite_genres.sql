CREATE TABLE reader_favorite_genres (
    profile_id UUID NOT NULL,
    genre_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_reader_favorite_genres PRIMARY KEY (profile_id, genre_id),
    CONSTRAINT fk_reader_favorite_genres_profile FOREIGN KEY (profile_id) REFERENCES reader_profiles (id)
);