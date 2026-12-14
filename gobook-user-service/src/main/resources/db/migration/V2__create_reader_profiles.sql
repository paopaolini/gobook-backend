CREATE TABLE reader_profiles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    username VARCHAR(50) NOT NULL,
    biography TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_reader_profiles_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT uk_reader_profiles_user UNIQUE (user_id),
    CONSTRAINT uk_reader_profiles_username UNIQUE (username)
);