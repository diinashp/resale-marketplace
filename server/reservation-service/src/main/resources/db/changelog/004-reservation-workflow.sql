--liquibase formatted sql
--changeset dshpakova:004-reservation-workflow
ALTER TABLE reservation DROP CONSTRAINT chk_reservation_status;
ALTER TABLE reservation ADD CONSTRAINT chk_reservation_status
    CHECK (status IN ('ACTIVE', 'CANCELLED', 'COMPLETED', 'PENDING', 'CANCELLING', 'COMPLETING', 'FAILED'));
ALTER TABLE reservation ADD COLUMN failure_code VARCHAR(32);
ALTER TABLE reservation ADD COLUMN lease_token UUID;
ALTER TABLE reservation ADD COLUMN lease_until TIMESTAMP WITH TIME ZONE;
ALTER TABLE reservation ADD COLUMN next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE reservation ADD COLUMN attempt_count INTEGER NOT NULL DEFAULT 0;
CREATE INDEX idx_reservation_pending ON reservation(next_attempt_at)
    WHERE status IN ('PENDING', 'CANCELLING', 'COMPLETING');
