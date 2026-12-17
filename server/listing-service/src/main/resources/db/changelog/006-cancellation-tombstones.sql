--liquibase formatted sql
--changeset dshpakova:006-cancellation-tombstones
ALTER TABLE listing_reservation ALTER COLUMN buyer_id DROP NOT NULL;
