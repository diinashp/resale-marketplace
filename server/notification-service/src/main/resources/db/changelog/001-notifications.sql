--liquibase formatted sql
--changeset dshpakova:001-notifications
CREATE TABLE processed_event (
    event_id UUID PRIMARY KEY,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE notification (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL REFERENCES processed_event(event_id),
    user_id UUID NOT NULL,
    reservation_id UUID NOT NULL,
    listing_id UUID NOT NULL,
    event_sequence BIGINT NOT NULL CHECK (event_sequence > 0),
    event_type VARCHAR(32) NOT NULL CHECK (event_type IN ('RESERVATION_CREATED', 'RESERVATION_CANCELLED', 'RESERVATION_COMPLETED')),
    message TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    UNIQUE (event_id, user_id)
);
CREATE INDEX idx_notification_user_created ON notification(user_id, created_at DESC);
