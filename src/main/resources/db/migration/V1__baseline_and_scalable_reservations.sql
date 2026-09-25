CREATE TABLE IF NOT EXISTS users (
    id UUID PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL,
    role VARCHAR(255) DEFAULT 'ROLE_ATTENDEE',
    auth_provider VARCHAR(255),
    provider_id VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS events (
    id UUID PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    event_start TIMESTAMP,
    event_end TIMESTAMP,
    venue VARCHAR(255) NOT NULL,
    sales_start TIMESTAMP,
    sales_end TIMESTAMP,
    status VARCHAR(255) NOT NULL,
    organizer_id UUID,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_event_organizer FOREIGN KEY (organizer_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS ticket_types (
    id UUID PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    price FLOAT(53) NOT NULL,
    description VARCHAR(255),
    total_available INTEGER NOT NULL,
    available_quantity INTEGER NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    event_id UUID,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_ticket_type_event FOREIGN KEY (event_id) REFERENCES events(id)
);

CREATE TABLE IF NOT EXISTS tickets (
    id UUID PRIMARY KEY,
    status VARCHAR(255) NOT NULL,
    ticket_type_id UUID,
    purchaser_id UUID,
    razorpay_order_id VARCHAR(255),
    razorpay_payment_id VARCHAR(255),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_ticket_type FOREIGN KEY (ticket_type_id) REFERENCES ticket_types(id),
    CONSTRAINT fk_ticket_purchaser FOREIGN KEY (purchaser_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS ticket_reservations (
    id UUID PRIMARY KEY,
    ticket_id UUID NOT NULL,
    ticket_type_id UUID NOT NULL,
    purchaser_id UUID NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    amount_paise BIGINT NOT NULL,
    status VARCHAR(255) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    inventory_held BOOLEAN NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_reservation_ticket FOREIGN KEY (ticket_id) REFERENCES tickets(id),
    CONSTRAINT fk_reservation_ticket_type FOREIGN KEY (ticket_type_id) REFERENCES ticket_types(id),
    CONSTRAINT fk_reservation_purchaser FOREIGN KEY (purchaser_id) REFERENCES users(id),
    CONSTRAINT uk_reservation_ticket UNIQUE (ticket_id),
    CONSTRAINT uk_reservation_user_idempotency UNIQUE (purchaser_id, idempotency_key)
);

CREATE TABLE IF NOT EXISTS qr_codes (
    id UUID PRIMARY KEY,
    status VARCHAR(255) NOT NULL,
    value TEXT NOT NULL,
    ticket_id UUID,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_qr_ticket FOREIGN KEY (ticket_id) REFERENCES tickets(id)
);

CREATE TABLE IF NOT EXISTS ticket_validations (
    id UUID PRIMARY KEY,
    status VARCHAR(255) NOT NULL,
    validation_method VARCHAR(255) NOT NULL,
    ticket_id UUID,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_validation_ticket FOREIGN KEY (ticket_id) REFERENCES tickets(id)
);

CREATE TABLE IF NOT EXISTS event_photos (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL,
    uploader_id UUID NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_type VARCHAR(255) NOT NULL,
    storage_path VARCHAR(255) NOT NULL,
    uploaded_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_photo_event FOREIGN KEY (event_id) REFERENCES events(id),
    CONSTRAINT fk_photo_uploader FOREIGN KEY (uploader_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS waitlist_entries (
    id UUID PRIMARY KEY,
    ticket_type_id UUID NOT NULL,
    user_id UUID NOT NULL,
    status VARCHAR(255) NOT NULL,
    notified_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_waitlist_ticket_type FOREIGN KEY (ticket_type_id) REFERENCES ticket_types(id),
    CONSTRAINT fk_waitlist_user FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS user_attending_events (
    user_id UUID NOT NULL,
    event_id UUID NOT NULL,
    PRIMARY KEY (user_id, event_id),
    CONSTRAINT fk_attendee_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_attendee_event FOREIGN KEY (event_id) REFERENCES events(id)
);

CREATE TABLE IF NOT EXISTS user_staffing_events (
    user_id UUID NOT NULL,
    event_id UUID NOT NULL,
    PRIMARY KEY (user_id, event_id),
    CONSTRAINT fk_staff_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_staff_event FOREIGN KEY (event_id) REFERENCES events(id)
);

CREATE TABLE IF NOT EXISTS outbox_messages (
    id UUID PRIMARY KEY,
    event_key VARCHAR(255) NOT NULL,
    event_type VARCHAR(255) NOT NULL,
    payload TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL,
    processed_at TIMESTAMP,
    attempts INTEGER NOT NULL DEFAULT 0,
    last_error VARCHAR(255),
    CONSTRAINT uk_outbox_event_key UNIQUE (event_key)
);

ALTER TABLE ticket_types ADD COLUMN IF NOT EXISTS available_quantity INTEGER;
ALTER TABLE ticket_types ADD COLUMN IF NOT EXISTS version BIGINT DEFAULT 0;
ALTER TABLE tickets DROP CONSTRAINT IF EXISTS tickets_status_check;

UPDATE ticket_types tt
SET total_available = (
    SELECT COUNT(*) FROM tickets t
    WHERE t.ticket_type_id = tt.id
      AND t.status IN ('PENDING_PAYMENT', 'PURCHASED', 'REFUND_PENDING')
)
WHERE total_available IS NULL;

UPDATE ticket_types tt
SET available_quantity = GREATEST(
        0,
        tt.total_available - (
            SELECT COUNT(*) FROM tickets t
            WHERE t.ticket_type_id = tt.id
              AND t.status IN ('PENDING_PAYMENT', 'PURCHASED', 'REFUND_PENDING')
        ))
WHERE available_quantity IS NULL;

UPDATE ticket_types SET version = 0 WHERE version IS NULL;
ALTER TABLE ticket_types ALTER COLUMN total_available SET NOT NULL;
ALTER TABLE ticket_types ALTER COLUMN available_quantity SET NOT NULL;
ALTER TABLE ticket_types ALTER COLUMN version SET NOT NULL;

INSERT INTO ticket_reservations (
    id, ticket_id, ticket_type_id, purchaser_id, idempotency_key, amount_paise,
    status, expires_at, inventory_held, created_at, updated_at)
SELECT
    t.id,
    t.id,
    t.ticket_type_id,
    t.purchaser_id,
    'legacy:' || CAST(t.id AS VARCHAR),
    ROUND(tt.price * 100),
    CASE
        WHEN t.status = 'PURCHASED' THEN 'CONFIRMED'
        WHEN t.status = 'REFUND_PENDING' THEN 'REFUND_PENDING'
        WHEN t.status = 'CANCELLED' THEN 'CANCELLED'
        WHEN t.status = 'EXPIRED' THEN 'EXPIRED'
        ELSE 'PENDING_PAYMENT'
    END,
    CASE
        WHEN t.status = 'PENDING_PAYMENT' THEN t.created_at + INTERVAL '15' MINUTE
        ELSE t.created_at
    END,
    CASE WHEN t.status IN ('PENDING_PAYMENT', 'PURCHASED', 'REFUND_PENDING') THEN TRUE ELSE FALSE END,
    t.created_at,
    t.updated_at
FROM tickets t
JOIN ticket_types tt ON tt.id = t.ticket_type_id
WHERE t.ticket_type_id IS NOT NULL
  AND t.purchaser_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM ticket_reservations r WHERE r.ticket_id = t.id);

CREATE UNIQUE INDEX IF NOT EXISTS uk_ticket_razorpay_order
    ON tickets (razorpay_order_id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_ticket_razorpay_payment
    ON tickets (razorpay_payment_id);
CREATE INDEX IF NOT EXISTS idx_ticket_type_status
    ON tickets (ticket_type_id, status);
CREATE INDEX IF NOT EXISTS idx_ticket_purchaser_created
    ON tickets (purchaser_id, created_at);
CREATE INDEX IF NOT EXISTS idx_reservation_status_expires
    ON ticket_reservations (status, expires_at);
CREATE INDEX IF NOT EXISTS idx_waitlist_order
    ON waitlist_entries (ticket_type_id, status, created_at);
CREATE INDEX IF NOT EXISTS idx_outbox_pending
    ON outbox_messages (processed_at, created_at);
