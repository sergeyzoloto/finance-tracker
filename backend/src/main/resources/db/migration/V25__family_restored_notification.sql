-- HIST-4 part c (ADR 0006, 15.5, 15.13; D-1320, D-1364): a book restore tells the other members of each family budget
-- it wrote to with a FAMILY_RESTORED notification. V20's CHECK on notification.kind is widened to allow it; nothing else
-- changes. Additive: the image before it never writes the kind.
ALTER TABLE notification DROP CONSTRAINT notification_kind_check;
ALTER TABLE notification ADD CONSTRAINT notification_kind_check
    CHECK (kind IN ('FAMILY_CHANGES', 'FAMILY_IMPORTED', 'MEMBER_JOINED', 'MEMBER_LEFT', 'SEAT_CLAIMED',
                    'FAMILY_RESTORED'));
