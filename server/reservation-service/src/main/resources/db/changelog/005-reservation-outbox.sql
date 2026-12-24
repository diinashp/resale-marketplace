--liquibase formatted sql
--changeset dshpakova:005-reservation-outbox
ALTER TABLE reservation ADD COLUMN event_sequence BIGINT NOT NULL DEFAULT 0;
CREATE TABLE reservation_outbox (
    event_id UUID PRIMARY KEY,
    reservation_id UUID NOT NULL REFERENCES reservation(id),
    event_sequence BIGINT NOT NULL,
    payload BYTEA NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    published_at TIMESTAMP WITH TIME ZONE,
    lease_token UUID,
    lease_until TIMESTAMP WITH TIME ZONE,
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    UNIQUE (reservation_id, event_sequence)
);
CREATE INDEX idx_outbox_pending ON reservation_outbox(next_attempt_at, created_at) WHERE published_at IS NULL;
