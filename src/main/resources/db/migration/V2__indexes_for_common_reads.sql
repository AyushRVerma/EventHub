-- Public event listing and organizer event/count queries.
CREATE INDEX IF NOT EXISTS idx_events_status
    ON events (status);
CREATE INDEX IF NOT EXISTS idx_events_organizer_status
    ON events (organizer_id, status);

-- Loading the ticket types displayed on an event details page.
CREATE INDEX IF NOT EXISTS idx_ticket_types_event
    ON ticket_types (event_id);

-- Counting reservations for a ticket type.
CREATE INDEX IF NOT EXISTS idx_reservations_ticket_type
    ON ticket_reservations (ticket_type_id);

-- Looking up a user by email.
CREATE INDEX IF NOT EXISTS idx_users_email
    ON users (email);
