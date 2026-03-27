CREATE TABLE users (
                       id BIGSERIAL PRIMARY KEY,
                       username VARCHAR(255) NOT NULL UNIQUE,
                       password VARCHAR(255) NOT NULL
);

CREATE TABLE urls (
                      id BIGSERIAL PRIMARY KEY,
                      user_id BIGINT NOT NULL REFERENCES users(id),
                      original_url TEXT NOT NULL,
                      short_code VARCHAR(255) NOT NULL UNIQUE,
                      is_expirable BOOLEAN NOT NULL,
                      is_active BOOLEAN NOT NULL,
                      password_protected BOOLEAN,
                      password_hash VARCHAR(255),
                      click_count BIGINT,
                      expires_at TIMESTAMP,
                      created_at TIMESTAMP
);