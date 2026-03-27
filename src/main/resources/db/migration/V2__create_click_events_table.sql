CREATE TABLE click_events (
                              id BIGSERIAL PRIMARY KEY,
                              short_code VARCHAR(255) NOT NULL REFERENCES urls(short_code),
                              clicked_at TIMESTAMP NOT NULL,
                              referrer TEXT,
                              device_type VARCHAR(50),
                              browser VARCHAR(100),
                              country VARCHAR(100),
                              city VARCHAR(100)
);

CREATE INDEX idx_click_events_short_code ON click_events(short_code);
CREATE INDEX idx_click_events_clicked_at ON click_events(clicked_at);