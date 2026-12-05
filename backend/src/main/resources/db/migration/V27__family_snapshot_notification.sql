-- HIST-5 part a (ADR 0006 section 16, D-1463, D-1464): a member's snapshot of a family budget tells its other members
-- with a FAMILY_SNAPSHOT_CREATED notification. V25's CHECK on notification.kind is widened to allow it; nothing else
-- changes. A family snapshot is a snapshot row on the family ledger (D-1462), which needs no change of the schema.
-- Additive: the image before it never writes the kind.
ALTER TABLE notification DROP CONSTRAINT notification_kind_check;
ALTER TABLE notification ADD CONSTRAINT notification_kind_check
    CHECK (kind IN ('FAMILY_CHANGES', 'FAMILY_IMPORTED', 'MEMBER_JOINED', 'MEMBER_LEFT', 'SEAT_CLAIMED',
                    'FAMILY_RESTORED', 'FAMILY_SNAPSHOT_CREATED'));
