-- One row per user per day: what they chose to do on purpose, when, and how
-- the half hour went (internal/days). Phones work offline and send whole
-- days, so updated_at is the phone's clock (the newest edit wins) and seq is
-- the server's own order of changes, which phones sync from.
CREATE SEQUENCE days_seq;

CREATE TABLE days (
    user_id        BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    date           DATE NOT NULL,
    target         TEXT NOT NULL,
    at             TEXT NOT NULL DEFAULT '',
    status         TEXT NOT NULL,
    elapsed_ms     BIGINT NOT NULL DEFAULT 0,
    run_started_at TIMESTAMPTZ,
    rolled_from    DATE,
    completed_at   TIMESTAMPTZ,
    line           TEXT NOT NULL DEFAULT '',
    updated_at     TIMESTAMPTZ NOT NULL,
    seq            BIGINT NOT NULL DEFAULT nextval('days_seq'),
    PRIMARY KEY (user_id, date)
);
CREATE INDEX days_user_seq_idx ON days (user_id, seq);
