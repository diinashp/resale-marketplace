--liquibase formatted sql
--changeset dshpakova:005-listing-reservations
ALTER TABLE listing ADD COLUMN reservation_id UUID;
CREATE UNIQUE INDEX idx_listing_reservation ON listing(reservation_id) WHERE reservation_id IS NOT NULL;
CREATE TABLE listing_reservation (
    reservation_id UUID PRIMARY KEY,
    listing_id UUID NOT NULL REFERENCES listing(id),
    buyer_id UUID NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('ACTIVE', 'RELEASED', 'SOLD'))
);
