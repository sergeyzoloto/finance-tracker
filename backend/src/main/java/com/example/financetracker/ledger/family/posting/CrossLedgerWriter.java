package com.example.financetracker.ledger.family.posting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import com.example.financetracker.ledger.ConflictException;
import com.example.financetracker.ledger.access.LedgerScope;
import com.example.financetracker.ledger.domain.EntryKind;
import com.example.financetracker.ledger.history.Cause;
import com.example.financetracker.ledger.history.HistoryContext;
import com.example.financetracker.ledger.history.HistoryService;
import com.example.financetracker.ledger.history.RecordType;
import com.example.financetracker.ledger.family.posting.PostedEntry.Line;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The only code that writes into a personal ledger it has no {@link LedgerScope} for (D-8; ADR 0003, topic E): the
 * members' posted entries of a family ledger, their links, and the accounts they post to, their "Debt to family
 * budget" and "Payments without a specified account". Only {@link FamilyPostingService} uses it
 * ({@code ArchitectureTests}), with the family ledger's scope of the member who acts.
 * <p>
 * Before it writes an entry, it checks every line against the member's accounts that D-8 allows: their debt account for
 * this family ledger; UNALLOCATED with one of the family's categories, for a share; "Payments without a specified
 * account", for a payment or a settlement; OPENING_BALANCE, for an opening balance or a correction; and the payer's
 * own account for their payment, and their FX_EXCHANGE for one in another currency than the record's (F4e, D-87), only
 * when the payer is the member who acts (D-14). Lines may be in any currency: a record posts in its own (D-45), so a
 * debt account holds several. Nothing else: not another user's
 * cards, other accounts or personal categories. Its one other operation is the detach of a member who leaves or is
 * removed ({@link #detach}, D-19), which creates personal categories in their ledger and moves references to them. The database's triggers (V7) check the same while
 * {@code app.writer} is {@code family-posting}, which the writer sets for its own statements only.
 */
@Component
class CrossLedgerWriter {

    static final String DEBT_CODE = "FAMILY_DEBT_";
    static final String PLACEHOLDER_CODE = "UNSPECIFIED_PAYMENTS";
    static final String PLACEHOLDER_NAME = "Payments without a specified account";
    static final String FX_CODE = "FX_EXCHANGE";
    /**
     * SQL: the entry {@code e} has a line on another account than FX_EXCHANGE and the debt accounts, so that its lines on
     * FX_EXCHANGE are an exchange's legs, not its side; a settlement's side on FX_EXCHANGE alone has none (D-71).
     */
    static final String OTHER_THAN_FX = """
            EXISTS (SELECT FROM posting o JOIN account oa ON oa.id = o.account_id
                    WHERE o.entry_id = e.id AND oa.family_ledger_id IS NULL AND NOT (oa.code = :fx AND oa.is_system))""";

    private static final Set<LinkType> PAYMENTS = Set.of(LinkType.PAYMENT, LinkType.SETTLEMENT);
    /** The longest category code (V2). */
    private static final int CODE_LENGTH = 50;

    private final HistoryService history;
    private final JdbcClient jdbc;

    CrossLedgerWriter(JdbcClient jdbc, HistoryService history) {
        this.history = history;
        this.jdbc = jdbc;
    }

    /**
     * Locks the family ledger's row, then the personal ledger row of every member with an account, by ascending ledger
     * id, each once per transaction (D-1234, D-1240): the order every family writer takes them in, before it locks or
     * writes any row of those personal ledgers.
     */
    void lockLedgers(LedgerScope family) {
        lockLedgers(family, family.ledgerId(), null);
    }

    /**
     * As {@link #lockLedgers(LedgerScope)} for the family ledger {@code familyId}, with the personal ledger of someone
     * who joins it in this transaction among the members' ({@code scope} is theirs, or the family's).
     */
    void lockLedgers(LedgerScope scope, long familyId, Long joining) {
        history.lockLedger(familyId);
        jdbc.sql("""
                SELECT p.ledger_id
                FROM ledger_member m
                JOIN ledger_member p ON p.user_sub = m.user_sub AND p.ledger_type = 'PERSONAL'
                WHERE m.ledger_id = :familyId AND m.user_sub IS NOT NULL
                UNION SELECT id FROM ledger WHERE id = :joining
                ORDER BY 1""")
                .param("familyId", familyId).param("joining", joining == null ? -1L : joining)
                .query(Long.class).list()
                .forEach(history::lockLedger);
    }

    /**
     * A book restore's personal ledgers (D-1316): those of every member with an account of each of the family ledgers,
     * and the restorer's own, by ascending id in one pass across them, each once per transaction. The caller holds the
     * family ledgers' rows already.
     */
    void lockBook(LedgerScope personal, List<Long> familyIds) {
        if (familyIds.isEmpty()) {
            history.lockLedger(personal.ledgerId());
            return;
        }
        jdbc.sql("""
                SELECT p.ledger_id
                FROM ledger_member m
                JOIN ledger_member p ON p.user_sub = m.user_sub AND p.ledger_type = 'PERSONAL'
                WHERE m.ledger_id IN (:familyIds) AND m.user_sub IS NOT NULL
                UNION SELECT id FROM ledger WHERE id = :own
                ORDER BY 1""")
                .param("familyIds", familyIds).param("own", personal.ledgerId())
                .query(Long.class).list()
                .forEach(history::lockLedger);
    }

    /** The personal ledger of an ACTIVE member with an account, and the accounts D-8 lets the writer post to there. */
    record MemberLedger(long ledgerId, String sub, Long debt, Long placeholder, Long unallocated, Long openingBalance,
            Long fxExchange) {
    }

    /** A link of a record that isn't detached, and its entry. */
    record Link(long id, Long entryId, long memberId, LinkType type, boolean systemOwned) {
    }

    /**
     * @throws IllegalStateException if the member isn't an ACTIVE member with an account of the family ledger
     */
    MemberLedger memberLedger(LedgerScope family, long memberId) {
        record Found(long ledgerId, String sub) {
        }
        Found found = jdbc.sql("""
                SELECT p.ledger_id, m.user_sub AS sub
                FROM ledger_member m
                JOIN ledger_member p ON p.user_sub = m.user_sub AND p.ledger_type = 'PERSONAL'
                WHERE m.ledger_id = :familyId AND m.id = :memberId AND m.status = 'ACTIVE'""")
                .param("familyId", family.ledgerId()).param("memberId", memberId)
                .query((row, n) -> new Found(row.getLong("ledger_id"), row.getString("sub")))
                .optional()
                .orElseThrow(() -> new IllegalStateException(
                        "Member %d of family ledger %d has no personal ledger".formatted(memberId, family.ledgerId())));
        return new MemberLedger(found.ledgerId(), found.sub(),
                accountId(family, found.ledgerId(), "family_ledger_id = :familyId", null),
                accountId(family, found.ledgerId(), "code = :code AND is_system", PLACEHOLDER_CODE),
                accountId(family, found.ledgerId(), "code = :code", "UNALLOCATED"),
                accountId(family, found.ledgerId(), "code = :code", "OPENING_BALANCE"),
                accountId(family, found.ledgerId(), "code = :code AND is_system", FX_CODE));
    }

    /**
     * The member's FX_EXCHANGE, the system account of every personal ledger (rule 4), for a side in another currency
     * than the record's (rule 9, D-87).
     *
     * @throws IllegalStateException if their ledger has none
     */
    long fxExchange(LedgerScope family, long memberId) {
        Long fx = memberLedger(family, memberId).fxExchange();
        if (fx == null) {
            throw new IllegalStateException("Member %d's personal ledger has no FX_EXCHANGE".formatted(memberId));
        }
        return fx;
    }

    /**
     * The member's OPENING_BALANCE, the system account of every personal ledger, for an opening balance (F5, D-18).
     *
     * @throws IllegalStateException if their ledger has none
     */
    long openingBalance(LedgerScope family, long memberId) {
        Long opening = memberLedger(family, memberId).openingBalance();
        if (opening == null) {
            throw new IllegalStateException("Member %d's personal ledger has no OPENING_BALANCE".formatted(memberId));
        }
        return opening;
    }

    /**
     * The member's "Debt to family budget" for this family ledger, created on first need: a system LIABILITY whose
     * default currency is the family's main currency at that moment, only a default (V2): it holds a line in every
     * currency the family's records are in (D-45, ADR 0004). Code {@code FAMILY_DEBT_<ledger id>}, named after the
     * family (topic E). If the member has an account of their own with that code, the next free {@code _2}, {@code _3}
     * and so on.
     */
    long debtAccount(LedgerScope family, long memberId) {
        MemberLedger member = memberLedger(family, memberId);
        if (member.debt() != null) {
            return member.debt();
        }
        record Family(String name, String baseCurrency) {
        }
        Family ledger = jdbc.sql("SELECT name, base_currency FROM ledger WHERE id = :familyId")
                .param("familyId", family.ledgerId())
                .query((row, n) -> new Family(row.getString("name"), row.getString("base_currency")))
                .single();
        String name = "Debt to family budget: " + ledger.name();
        for (int n = 1; n <= 100; n++) {
            String code = DEBT_CODE + family.ledgerId() + (n == 1 ? "" : "_" + n);
            asWriter(family, null, () -> jdbc.sql("""
                    INSERT INTO account (user_id, ledger_id, code, name, type, default_currency, is_system,
                                         family_ledger_id)
                    VALUES (:sub, :ledgerId, :code, :name, 'LIABILITY', :currency, TRUE, :familyId)
                    ON CONFLICT DO NOTHING""")
                    .param("sub", member.sub()).param("ledgerId", member.ledgerId()).param("code", code)
                    .param("name", name.length() > 100 ? name.substring(0, 100) : name)
                    .param("currency", ledger.baseCurrency()).param("familyId", family.ledgerId())
                    .update());
            Long created = accountId(family, member.ledgerId(), "family_ledger_id = :familyId", null);
            if (created != null) {
                return created;
            }
        }
        throw new IllegalStateException("No free code for the debt account of member " + memberId);
    }

    /**
     * Links the debt account of a member who returns (F6a, D-26) to the family ledger again, while they are ACTIVE: the
     * account their detach left as an ordinary liability ({@link #formerDebt}), a system account again, not archived,
     * named after the family as it is called now. With none, the next {@link #debtAccount} creates one.
     */
    void relinkDebt(LedgerScope family, long memberId) {
        MemberLedger member = memberLedger(family, memberId);
        if (member.debt() != null) {
            return;
        }
        Long former = formerDebt(family, member.ledgerId(), family.ledgerId(), memberId);
        if (former == null) {
            return;
        }
        String familyName = jdbc.sql("SELECT name FROM ledger WHERE id = :familyId")
                .param("familyId", family.ledgerId()).query(String.class).single();
        String name = "Debt to family budget: " + familyName;
        asWriter(family, null, () -> jdbc.sql("""
                UPDATE account SET family_ledger_id = :familyId, is_system = TRUE, archived_at = NULL, name = :name
                WHERE id = :accountId AND ledger_id = :ledgerId""")
                .param("familyId", family.ledgerId()).param("name", name.length() > 100 ? name.substring(0, 100) : name)
                .param("accountId", former).param("ledgerId", member.ledgerId())
                .update());
    }

    /**
     * Attaches again the links of a member who returns (F6a, D-26) that are for records dated on or after their new
     * join date, which isn't deleted, while their entry is still a family kind in their personal ledger: their own
     * entries of before they left for records that the family ledger now posts to them again (records of the day they
     * returned, or dated later). Posting them anew would count those records twice in their personal reports; attached,
     * the re-post brings each in line with its record. A link on one of their own accounts stays theirs (not
     * system-owned). Called while the member is ACTIVE, before the records are posted.
     */
    void reattach(LedgerScope family, long memberId) {
        MemberLedger member = memberLedger(family, memberId);
        asWriter(family, null, () -> jdbc.sql("""
                UPDATE family_entry_link l
                SET detached_at = NULL,
                    system_owned = NOT EXISTS (
                        SELECT FROM posting p JOIN account a ON a.id = p.account_id
                        WHERE p.entry_id = l.entry_id AND a.family_ledger_id IS NULL AND a.code <> 'UNALLOCATED'
                          AND NOT (a.is_system AND a.code IN (:placeholder, :fx, 'OPENING_BALANCE'))
                          AND NOT (a.type = 'LIABILITY' AND a.id = :debt))
                FROM family_record r, journal_entry e
                WHERE l.family_ledger_id = :familyId AND l.member_id = :memberId AND l.detached_at IS NOT NULL
                  AND l.record_id = r.id AND r.ledger_id = :familyId AND r.deleted_at IS NULL
                  AND r.record_date >= (SELECT join_date FROM ledger_member WHERE id = :memberId)
                  AND e.id = l.entry_id AND e.ledger_id = :personalId AND e.kind LIKE 'FAMILY\\_%'
                  AND NOT EXISTS (SELECT FROM family_entry_link o
                                  WHERE o.record_id = l.record_id AND o.member_id = l.member_id
                                    AND o.link_type = l.link_type AND o.detached_at IS NULL)""")
                .param("placeholder", PLACEHOLDER_CODE).param("fx", FX_CODE)
                .param("debt", member.debt() == null ? -1L : member.debt())
                .param("familyId", family.ledgerId()).param("memberId", memberId)
                .param("personalId", member.ledgerId())
                .update());
    }

    /**
     * The debt account that a member's detach left in their personal ledger (D-19): the liability their family entries
     * of the family ledger posted to, else the one with the debt account's code ({@code FAMILY_DEBT_<ledger id>},
     * topic E, "found by its code"); null if there is none.
     *
     * @param scope a scope of the caller's: the family ledger's of the member who returns, or before they accept, their
     *        personal ledger
     */
    Long formerDebt(LedgerScope scope, long personalLedgerId, long familyLedgerId, long memberId) {
        return jdbc.sql("""
                SELECT a.id FROM account a
                WHERE a.ledger_id = :personalId AND a.family_ledger_id IS NULL AND a.type = 'LIABILITY'
                  AND (a.code = :code OR EXISTS (SELECT FROM family_entry_link l JOIN posting p ON p.entry_id = l.entry_id
                                                 WHERE p.account_id = a.id AND l.family_ledger_id = :familyId
                                                   AND l.member_id = :memberId))
                ORDER BY EXISTS (SELECT FROM family_entry_link l JOIN posting p ON p.entry_id = l.entry_id
                                 WHERE p.account_id = a.id AND l.family_ledger_id = :familyId
                                   AND l.member_id = :memberId) DESC, a.id
                LIMIT 1""")
                .param("personalId", personalLedgerId).param("code", DEBT_CODE + familyLedgerId)
                .param("familyId", familyLedgerId).param("memberId", memberId)
                .query(Long.class).optional().orElse(null);
    }

    /**
     * The member's "Payments without a specified account", created on first need: a system ASSET, code
     * {@code UNSPECIFIED_PAYMENTS} (topic E).
     *
     * @throws ConflictException if the member has an account of their own with that code
     */
    long placeholder(LedgerScope family, long memberId) {
        MemberLedger member = memberLedger(family, memberId);
        if (member.placeholder() != null) {
            return member.placeholder();
        }
        asWriter(family, null, () -> jdbc.sql("""
                INSERT INTO account (user_id, ledger_id, code, name, type, is_system)
                VALUES (:sub, :ledgerId, :code, :name, 'ASSET', TRUE)
                ON CONFLICT DO NOTHING""")
                .param("sub", member.sub()).param("ledgerId", member.ledgerId()).param("code", PLACEHOLDER_CODE)
                .param("name", PLACEHOLDER_NAME)
                .update());
        Long created = accountId(family, member.ledgerId(), "code = :code AND is_system", PLACEHOLDER_CODE);
        if (created == null) {
            throw new ConflictException(("You have an account with the code %s; rename the family budget's "
                    + "\"%s\" needs that code").formatted(PLACEHOLDER_CODE, PLACEHOLDER_NAME));
        }
        return created;
    }

    /** The record's links that aren't detached. */
    List<Link> links(LedgerScope family, long recordId) {
        return jdbc.sql("""
                SELECT id, entry_id, member_id, link_type, system_owned FROM family_entry_link
                WHERE family_ledger_id = :familyId AND record_id = :recordId AND detached_at IS NULL
                ORDER BY id""")
                .param("familyId", family.ledgerId()).param("recordId", recordId)
                .query((row, n) -> new Link(row.getLong("id"), row.getObject("entry_id", Long.class),
                        row.getLong("member_id"), LinkType.valueOf(row.getString("link_type")),
                        row.getBoolean("system_owned")))
                .list();
    }

    /**
     * The member's opening balance's link (F5), or their correction's (a returning member's, F6a, D-26), that isn't
     * detached, or null.
     */
    Link openingLink(LedgerScope family, long memberId, LinkType type) {
        if (type != LinkType.OPENING_BALANCE && type != LinkType.CORRECTION) {
            throw new IllegalArgumentException("Not an opening balance's link type: " + type);
        }
        return jdbc.sql("""
                SELECT id, entry_id, member_id, link_type, system_owned FROM family_entry_link
                WHERE family_ledger_id = :familyId AND member_id = :memberId AND link_type = :type
                  AND detached_at IS NULL""")
                .param("familyId", family.ledgerId()).param("memberId", memberId).param("type", type.name())
                .query((row, n) -> new Link(row.getLong("id"), row.getObject("entry_id", Long.class),
                        row.getLong("member_id"), LinkType.valueOf(row.getString("link_type")),
                        row.getBoolean("system_owned")))
                .optional().orElse(null);
    }

    /**
     * Whether the link's entry has the date, the memo, the owner and the lines of the wanted one, so that re-posting
     * leaves it.
     */
    boolean holds(LedgerScope family, Link link, PostedEntry wanted) {
        if (link.entryId() == null) {
            return false;
        }
        List<LocalDate> dates = new ArrayList<>();
        List<String> memos = new ArrayList<>();
        List<Long> payees = new ArrayList<>();
        List<Line> lines = new ArrayList<>();
        jdbc.sql("""
                SELECT e.entry_date, e.memo, e.payee_id, p.account_id, p.currency, p.amount, p.category_id,
                       p.counterparty_id
                FROM family_entry_link l
                JOIN journal_entry e ON e.id = l.entry_id
                JOIN posting p ON p.entry_id = e.id
                WHERE l.id = :linkId AND l.family_ledger_id = :familyId
                ORDER BY p.line_no""")
                .param("linkId", link.id()).param("familyId", family.ledgerId())
                .query(row -> {
                    dates.add(row.getObject("entry_date", LocalDate.class));
                    memos.add(row.getString("memo"));
                    payees.add(row.getObject("payee_id", Long.class));
                    lines.add(new Line(row.getLong("account_id"), row.getString("currency"),
                            row.getBigDecimal("amount"), row.getObject("category_id", Long.class),
                            row.getObject("counterparty_id", Long.class)));
                });
        return !dates.isEmpty()
                && wanted.sameAs(dates.getFirst(), memos.getFirst(), payees.getFirst(), link.systemOwned(), lines);
    }

    /**
     * A payment's side of the payer: the account it is paid from, or "Payments without a specified account", the
     * payer's note on it, the amount on that account in its currency (above 0; F4e), and, as the payer's own,
     * the counterparty of the account's line (D-80, when the account requires one) and the payee (D-81).
     */
    record PaymentSide(Long accountId, boolean later, String memo, BigDecimal amount, String currency,
            Long counterpartyId, Long payeeId) {
    }

    /**
     * The side of the payment or settlement that the link names: the line that is neither on the debt account nor on
     * FX_EXCHANGE, or for a settlement's side on FX_EXCHANGE alone (D-71), that line.
     */
    PaymentSide paymentSide(LedgerScope family, Link link) {
        if (!PAYMENTS.contains(link.type()) || link.entryId() == null) {
            throw new IllegalStateException("Link %d is not a payment's".formatted(link.id()));
        }
        return jdbc.sql("""
                SELECT a.id, a.code = :placeholder AND a.is_system AS later, e.memo, abs(p.amount) AS amount, p.currency,
                       p.counterparty_id, e.payee_id
                FROM family_entry_link l
                JOIN journal_entry e ON e.id = l.entry_id
                JOIN posting p ON p.entry_id = e.id
                JOIN account a ON a.id = p.account_id
                WHERE l.id = :linkId AND l.family_ledger_id = :familyId AND a.family_ledger_id IS NULL
                  AND NOT (a.code = :fx AND a.is_system AND\s""" + OTHER_THAN_FX + ")")
                .param("placeholder", PLACEHOLDER_CODE).param("fx", FX_CODE).param("linkId", link.id())
                .param("familyId", family.ledgerId())
                .query((row, n) -> new PaymentSide(row.getLong("id"), row.getBoolean("later"), row.getString("memo"),
                        row.getBigDecimal("amount"), row.getString("currency"),
                        row.getObject("counterparty_id", Long.class), row.getObject("payee_id", Long.class)))
                .single();
    }

    /** Writes the entry into the member's personal ledger, with its link. */
    void write(LedgerScope family, PostedEntry entry) {
        MemberLedger member = memberLedger(family, entry.memberId());
        check(family, entry, member);
        asWriter(family, ownLedger(family, entry, member), () -> {
            long entryId = jdbc.sql("""
                    INSERT INTO journal_entry (user_id, ledger_id, entry_date, kind, memo, payee_id)
                    VALUES (:sub, :ledgerId, :date, :kind, :memo, :payeeId) RETURNING id""")
                    .param("sub", member.sub()).param("ledgerId", member.ledgerId()).param("date", entry.date())
                    .param("kind", entry.kind().name()).param("memo", entry.memo()).param("payeeId", entry.payeeId())
                    .query(Long.class).single();
            insertLines(family, entryId, entry);
            return jdbc.sql("""
                    INSERT INTO family_entry_link (entry_id, family_ledger_id, member_id, record_id, link_type,
                                                   system_owned)
                    VALUES (:entryId, :familyId, :memberId, :recordId, :link, :systemOwned)""")
                    .param("entryId", entryId).param("familyId", family.ledgerId())
                    .param("memberId", entry.memberId()).param("recordId", entry.recordId())
                    .param("link", entry.link().name()).param("systemOwned", entry.systemOwned())
                    .update();
        });
    }

    /**
     * Replaces the link's entry's date, memo and lines with the wanted ones: a new version of the same entry. A payment
     * moved from "Payments without a specified account" to the payer's own account becomes theirs, and back (D-14).
     */
    void replace(LedgerScope family, Link link, PostedEntry entry) {
        MemberLedger member = memberLedger(family, entry.memberId());
        if (link.memberId() != entry.memberId() || link.type() != entry.link() || link.entryId() == null) {
            throw new IllegalStateException("Link %d is not for this entry".formatted(link.id()));
        }
        requireOwnIfTheirs(family, link);
        check(family, entry, member);
        asWriter(family, ownLedger(family, entry, member), () -> {
            jdbc.sql("""
                    UPDATE journal_entry SET entry_date = :date, memo = :memo, payee_id = :payeeId,
                        version = version + 1, updated_at = now()
                    WHERE id = :entryId AND ledger_id = :ledgerId""")
                    .param("date", entry.date()).param("memo", entry.memo()).param("payeeId", entry.payeeId())
                    .param("entryId", link.entryId())
                    .param("ledgerId", member.ledgerId())
                    .update();
            if (link.systemOwned() != entry.systemOwned()) {
                jdbc.sql("""
                        UPDATE family_entry_link SET system_owned = :systemOwned
                        WHERE id = :linkId AND family_ledger_id = :familyId""")
                        .param("systemOwned", entry.systemOwned()).param("linkId", link.id())
                        .param("familyId", family.ledgerId())
                        .update();
            }
            jdbc.sql("DELETE FROM posting WHERE entry_id = :entryId").param("entryId", link.entryId()).update();
            insertLines(family, link.entryId(), entry);
            return null;
        });
    }

    /**
     * The record's attached links take its last_revision (HIST-3, D-1157): they were just written, re-posted or found
     * to hold what the record wants, so they are posted at it. Only links whose counter differs are written.
     */
    void stampPosted(LedgerScope family, long recordId) {
        asWriter(family, null, () -> jdbc.sql("""
                UPDATE family_entry_link l SET posted_revision = r.last_revision
                FROM family_record r
                WHERE l.family_ledger_id = :familyId AND l.record_id = :recordId AND l.detached_at IS NULL
                  AND r.id = l.record_id AND r.ledger_id = :familyId AND l.posted_revision <> r.last_revision""")
                .param("familyId", family.ledgerId()).param("recordId", recordId)
                .update());
    }

    /**
     * As {@link #stampPosted(LedgerScope, long)}, for the member's links only: with acceptance on, a change set posts
     * to its actor alone (HIST-3, D-1161), and the others' links keep the revision they were posted at.
     */
    void stampPosted(LedgerScope family, long recordId, long memberId) {
        asWriter(family, null, () -> jdbc.sql("""
                UPDATE family_entry_link l SET posted_revision = r.last_revision
                FROM family_record r
                WHERE l.family_ledger_id = :familyId AND l.record_id = :recordId AND l.member_id = :memberId
                  AND l.detached_at IS NULL
                  AND r.id = l.record_id AND r.ledger_id = :familyId AND l.posted_revision <> r.last_revision""")
                .param("familyId", family.ledgerId()).param("recordId", recordId).param("memberId", memberId)
                .update());
    }

    /** Deletes the link and its entry, with the entry's postings. */
    void delete(LedgerScope family, Link link) {
        requireOwnIfTheirs(family, link);
        asWriter(family, null, () -> {
            if (link.entryId() != null) {
                jdbc.sql("""
                        DELETE FROM journal_entry e USING family_entry_link l
                        WHERE e.id = l.entry_id AND l.id = :linkId AND l.family_ledger_id = :familyId""")
                        .param("linkId", link.id()).param("familyId", family.ledgerId())
                        .update();
            }
            return jdbc.sql("DELETE FROM family_entry_link WHERE id = :linkId AND family_ledger_id = :familyId")
                    .param("linkId", link.id()).param("familyId", family.ledgerId())
                    .update();
        });
    }

    /**
     * Detaches the member from the family ledger (D-19, D-33; ADR 0003, topic E), while they are still ACTIVE: the
     * only other thing this writer does besides records' entries. In their personal ledger:
     * <ol>
     * <li>their links to the family ledger are detached and no longer system-owned, so the posted entries become
     * ordinary personal entries of theirs;
     * <li>for every family category their personal ledger refers to, a personal category with its code and type and
     * the family category's current name, unless they have one with that code and type already (the merged ones were
     * deleted, D-33); if their code is taken by a personal category of the other type (D-30), the copy's code gets
     * {@code _2}, {@code _3} and so on; then the references move to it;
     * <li>their debt account for the family ledger stops naming it and is no longer a system account: an ordinary
     * liability, named after the family, that keeps its balance.
     * </ol>
     * Afterwards no row of their personal ledger references the family ledger. Nothing is posted.
     *
     * @return the personal categories the references moved to, by the family category's id
     */
    Map<Long, Long> detach(LedgerScope family, long memberId) {
        try (HistoryContext.Frame leaving = HistoryContext.open(Cause.LEAVE, null)) {
            return detachRows(family, memberId);
        }
    }

    private Map<Long, Long> detachRows(LedgerScope family, long memberId) {
        MemberLedger member = memberLedger(family, memberId);
        asWriter(family, null, () -> jdbc.sql("""
                UPDATE family_entry_link SET detached_at = now(), system_owned = FALSE
                WHERE family_ledger_id = :familyId AND member_id = :memberId AND detached_at IS NULL""")
                .param("familyId", family.ledgerId()).param("memberId", memberId)
                .update());
        record Used(long id, String code, String name, String type) {
        }
        List<Used> used = jdbc.sql("""
                SELECT DISTINCT c.id, c.code, c.name, c.type
                FROM posting p
                JOIN journal_entry e ON e.id = p.entry_id
                JOIN category c ON c.id = p.category_id
                WHERE e.ledger_id = :personalId AND c.ledger_id = :familyId
                ORDER BY c.code""")
                .param("personalId", member.ledgerId()).param("familyId", family.ledgerId())
                .query((row, n) -> new Used(row.getLong("id"), row.getString("code"), row.getString("name"),
                        row.getString("type")))
                .list();
        Map<Long, Long> copies = new LinkedHashMap<>();
        List<Long> movedEntries = new ArrayList<>();
        for (Used category : used) {
            Long copy = jdbc.sql("""
                    SELECT id FROM category WHERE ledger_id = :personalId AND code = :code AND type = :type""")
                    .param("personalId", member.ledgerId()).param("code", category.code())
                    .param("type", category.type())
                    .query(Long.class).optional().orElse(null);
            for (int n = 1; copy == null && n <= 100; n++) {
                String suffix = n == 1 ? "" : "_" + n;
                String code = category.code().substring(0, Math.min(category.code().length(),
                        CODE_LENGTH - suffix.length())) + suffix;
                copy = jdbc.sql("""
                        INSERT INTO category (user_id, ledger_id, code, name, type)
                        VALUES (:sub, :personalId, :code, :name, :type)
                        ON CONFLICT DO NOTHING
                        RETURNING id""")
                        .param("sub", member.sub()).param("personalId", member.ledgerId()).param("code", code)
                        .param("name", category.name()).param("type", category.type())
                        .query(Long.class).optional().orElse(null);
            }
            if (copy == null) {
                throw new IllegalStateException("No free code for the copy of category " + category.code());
            }
            // The links are detached by now, so these are ordinary personal entries: the posting guard (V7) lets
            // anyone but the writer change them, and the writer only writes family kinds to family categories.
            movedEntries.addAll(jdbc.sql("""
                    SELECT DISTINCT entry_id FROM posting
                    WHERE category_id = :familyCategory
                      AND entry_id IN (SELECT id FROM journal_entry WHERE ledger_id = :personalId)""")
                    .param("familyCategory", category.id()).param("personalId", member.ledgerId())
                    .query(Long.class).list());
            jdbc.sql("""
                    UPDATE posting SET category_id = :copy
                    WHERE category_id = :familyCategory
                      AND entry_id IN (SELECT id FROM journal_entry WHERE ledger_id = :personalId)""")
                    .param("copy", copy).param("familyCategory", category.id())
                    .param("personalId", member.ledgerId())
                    .update();
            copies.put(category.id(), copy);
        }
        List<Long> debtAccounts = jdbc.sql("""
                SELECT id FROM account WHERE ledger_id = :personalId AND family_ledger_id = :familyId""")
                .param("personalId", member.ledgerId()).param("familyId", family.ledgerId())
                .query(Long.class).list();
        jdbc.sql("""
                UPDATE account SET family_ledger_id = NULL, is_system = FALSE
                WHERE ledger_id = :personalId AND family_ledger_id = :familyId""")
                .param("personalId", member.ledgerId()).param("familyId", family.ledgerId())
                .update();
        // What the departure changed in the member's own ledger is the member's records, written by the system
        // (ADR 0006, 2.2): the copies of the family categories, their entries, and the debt account, which is an
        // ordinary liability from now on.
        copies.values().stream().distinct()
                .forEach(copy -> history.changed(member.ledgerId(), RecordType.CATEGORY, copy));
        movedEntries.stream().distinct().forEach(entry -> history.changed(member.ledgerId(), RecordType.ENTRY, entry));
        debtAccounts.forEach(account -> history.changed(member.ledgerId(), RecordType.ACCOUNT, account));
        return copies;
    }

    /**
     * An entry on a member's own account is theirs (not system-owned): only that member, acting, changes or deletes it
     * (D-8, D-28). Another member's change never reaches it.
     *
     * @throws IllegalStateException if the link's entry is another member's own: a bug, never a user's mistake
     */
    private static void requireOwnIfTheirs(LedgerScope family, Link link) {
        if (!link.systemOwned() && link.memberId() != family.memberId()) {
            throw new IllegalStateException(("The family posting refuses to change the entry of link %d: it is member "
                    + "%d's own, on an account of theirs, and member %d acts").formatted(link.id(), link.memberId(),
                    family.memberId()));
        }
    }

    private void insertLines(LedgerScope family, long entryId, PostedEntry entry) {
        for (int i = 0; i < entry.lines().size(); i++) {
            Line line = entry.lines().get(i);
            jdbc.sql("""
                    INSERT INTO posting (entry_id, line_no, account_id, currency, amount, category_id, counterparty_id)
                    VALUES (:entryId, :lineNo, :accountId, :currency, :amount, :categoryId, :counterpartyId)""")
                    .param("entryId", entryId).param("lineNo", i).param("accountId", line.accountId())
                    .param("currency", line.currency()).param("amount", line.amount())
                    .param("categoryId", line.categoryId()).param("counterpartyId", line.counterpartyId())
                    .update();
        }
    }

    /**
     * Refuses an entry that D-8 doesn't allow: every line on one of the member's allowed accounts for the entry's link,
     * the kind that belongs to the link, a record of this family ledger, a posting to the debt account, and a memo or a
     * payee (D-81) only on the payment of the member who acts: their own private note and their own counterparty
     * (F4c). A counterparty goes only on the line of the payer's own account, which requires one (D-80).
     *
     * @throws IllegalStateException naming the first line it refuses: a bug, never a user's mistake
     */
    private void check(LedgerScope family, PostedEntry entry, MemberLedger member) {
        EntryKind kind = switch (entry.link()) {
            case SHARE -> EntryKind.FAMILY_SHARE;
            case PAYMENT -> EntryKind.FAMILY_PAYMENT;
            case SETTLEMENT -> EntryKind.FAMILY_SETTLEMENT;
            case OPENING_BALANCE -> EntryKind.FAMILY_OPENING;
            case CORRECTION -> EntryKind.FAMILY_CORRECTION;
        };
        if (entry.kind() != kind) {
            throw refused(entry, "a %s link takes an entry of kind %s".formatted(entry.link(), kind));
        }
        if (entry.memo() != null && (entry.link() != LinkType.PAYMENT || entry.memberId() != family.memberId())) {
            throw refused(entry, "only the payer's own payment takes a note, their own");
        }
        if (entry.payeeId() != null && (entry.link() != LinkType.PAYMENT || entry.memberId() != family.memberId()
                || !counterpartyOf(family, member.ledgerId(), entry.payeeId()))) {
            throw refused(entry, "only the payer's own payment takes a payee, one of their own counterparties");
        }
        if (entry.recordId() != null && !jdbc.sql("""
                SELECT EXISTS (SELECT FROM family_record WHERE id = :recordId AND ledger_id = :familyId)""")
                .param("recordId", entry.recordId()).param("familyId", family.ledgerId())
                .query(Boolean.class).single()) {
            throw refused(entry, "record %d is not of family ledger %d".formatted(entry.recordId(),
                    family.ledgerId()));
        }
        boolean own = ownAccountLine(family, entry, member).isPresent();
        if (entry.systemOwned() == own) {
            throw refused(entry, own ? "a payment with the payer's own account is theirs, not the family budget's"
                    : "only a payment with the payer's own account is not the family budget's");
        }
        boolean debt = false;
        Optional<Long> ownLine = ownAccountLine(family, entry, member);
        for (Line line : entry.lines()) {
            long account = line.accountId();
            boolean allowed;
            if (line.counterpartyId() != null && !(ownLine.filter(id -> id == account).isPresent()
                    && counterpartyOf(family, member.ledgerId(), line.counterpartyId()))) {
                throw refused(entry, "a counterparty goes only on the line of the payer's own account, and is one of "
                        + "theirs");
            }
            if (Long.valueOf(account).equals(member.debt())) {
                allowed = line.categoryId() == null;
                debt = true;
            } else if (Long.valueOf(account).equals(member.unallocated())) {
                allowed = entry.link() == LinkType.SHARE && line.categoryId() != null
                        && familyCategory(family, line.categoryId());
            } else if (Long.valueOf(account).equals(member.placeholder())) {
                allowed = PAYMENTS.contains(entry.link()) && line.categoryId() == null;
            } else if (Long.valueOf(account).equals(member.openingBalance())) {
                allowed = (entry.link() == LinkType.OPENING_BALANCE || entry.link() == LinkType.CORRECTION)
                        && line.categoryId() == null;
            } else if (Long.valueOf(account).equals(member.fxExchange())) {
                // A side in another currency than the base currency, which only its member names (F4e, D-8).
                allowed = PAYMENTS.contains(entry.link()) && entry.memberId() == family.memberId()
                        && line.categoryId() == null;
            } else {
                allowed = !entry.systemOwned() && line.categoryId() == null
                        && ownAccountLine(family, entry, member).filter(id -> id == account).isPresent();
            }
            if (!allowed) {
                throw refused(entry, "account %d is not one it may post a %s to".formatted(account, entry.link()));
            }
        }
        if (!debt) {
            throw refused(entry, "it posts nothing to the member's debt account");
        }
    }

    /**
     * The payer's own account in a payment, if the payer is the member who acts (D-14) and the account is one they
     * pay with: an ASSET or LIABILITY of their personal ledger that isn't a debt account or the placeholder. One that
     * requires a counterparty pays only an expense, as its own payment (D-80), or a settlement's side (D-148); the line
     * then names one. A settlement's side on FX_EXCHANGE alone, with no other account than the debt account, is on
     * the member's own FX_EXCHANGE (D-71: a conversion of the family debt, which the import records).
     */
    private Optional<Long> ownAccountLine(LedgerScope family, PostedEntry entry, MemberLedger member) {
        if (!PAYMENTS.contains(entry.link()) || entry.memberId() != family.memberId()) {
            return Optional.empty();
        }
        if (entry.link() == LinkType.SETTLEMENT && member.fxExchange() != null && entry.lines().stream()
                .allMatch(line -> line.accountId() == member.fxExchange() || Long.valueOf(line.accountId())
                        .equals(member.debt()))
                && entry.lines().stream().filter(line -> line.accountId() == member.fxExchange()).count() == 1) {
            return Optional.of(member.fxExchange());
        }
        for (Line line : entry.lines()) {
            if (Long.valueOf(line.accountId()).equals(member.debt())
                    || Long.valueOf(line.accountId()).equals(member.placeholder())
                    || Long.valueOf(line.accountId()).equals(member.fxExchange())) {
                continue;
            }
            boolean payable = jdbc.sql("""
                    SELECT EXISTS (SELECT FROM account
                                   WHERE id = :accountId AND ledger_id = :ledgerId AND type IN ('ASSET', 'LIABILITY')
                                     AND family_ledger_id IS NULL AND code <> :placeholder
                                     AND (NOT requires_counterparty OR :counterpartyAllowed AND :counterparty))""")
                    .param("accountId", line.accountId()).param("ledgerId", member.ledgerId())
                    .param("placeholder", PLACEHOLDER_CODE)
                    .param("counterpartyAllowed", counterpartyAllowed(family, entry))
                    .param("counterparty", line.counterpartyId() != null)
                    .query(Boolean.class).single();
            return payable ? Optional.of(line.accountId()) : Optional.empty();
        }
        return Optional.empty();
    }

    /**
     * Whether the entry may have a counterparty on its own account's line: the payment of an expense (D-80), or a side
     * of a settlement (D-148).
     */
    private boolean counterpartyAllowed(LedgerScope family, PostedEntry entry) {
        String type = switch (entry.link()) {
            case PAYMENT -> "EXPENSE";
            case SETTLEMENT -> "SETTLEMENT";
            default -> null;
        };
        return type != null && entry.recordId() != null && jdbc.sql("""
                SELECT EXISTS (SELECT FROM family_record
                               WHERE id = :recordId AND ledger_id = :familyId AND type = :type)""")
                .param("recordId", entry.recordId()).param("familyId", family.ledgerId()).param("type", type)
                .query(Boolean.class).single();
    }

    /** Whether the counterparty is one of the personal ledger's. */
    private boolean counterpartyOf(LedgerScope family, long personalLedgerId, long counterpartyId) {
        return jdbc.sql("SELECT EXISTS (SELECT FROM counterparty WHERE id = :id AND ledger_id = :ledgerId)")
                .param("id", counterpartyId).param("ledgerId", personalLedgerId)
                .query(Boolean.class).single();
    }

    /**
     * The personal ledger the database lets take the payer's own account and their FX_EXCHANGE: theirs, for their own
     * payment or side when they are the one who acts; on "Specify later" only FX_EXCHANGE is of theirs (F4e).
     */
    private Long ownLedger(LedgerScope family, PostedEntry entry, MemberLedger member) {
        return PAYMENTS.contains(entry.link()) && entry.memberId() == family.memberId() ? member.ledgerId() : null;
    }

    private boolean familyCategory(LedgerScope family, long categoryId) {
        return jdbc.sql("SELECT EXISTS (SELECT FROM category WHERE id = :categoryId AND ledger_id = :familyId)")
                .param("categoryId", categoryId).param("familyId", family.ledgerId())
                .query(Boolean.class).single();
    }

    private Long accountId(LedgerScope family, long ledgerId, String condition, String code) {
        var statement = jdbc.sql("SELECT id FROM account WHERE ledger_id = :ledgerId AND " + condition)
                .param("ledgerId", ledgerId);
        if (condition.contains(":familyId")) {
            statement = statement.param("familyId", family.ledgerId());
        }
        if (code != null) {
            statement = statement.param("code", code);
        }
        return statement.query(Long.class).optional().orElse(null);
    }

    /**
     * Runs the work with {@code app.writer} set to {@code family-posting}, and {@code app.own_ledger} to the personal
     * ledger that may take the payer's own account, if any; both are cleared again afterwards, so that the rest of the
     * transaction runs without them. A failure ends the transaction anyway.
     */
    private <T> T asWriter(LedgerScope family, Long ownLedger, Supplier<T> work) {
        jdbc.sql("SELECT set_config('app.writer', 'family-posting', true), set_config('app.own_ledger', :own, true)")
                .param("own", ownLedger == null ? "" : ownLedger.toString())
                .query().singleRow();
        T result = work.get();
        jdbc.sql("SELECT set_config('app.writer', '', true), set_config('app.own_ledger', '', true)")
                .query().singleRow();
        return result;
    }

    private static IllegalStateException refused(PostedEntry entry, String why) {
        return new IllegalStateException("The family posting refuses an entry for member %d: %s"
                .formatted(entry.memberId(), why));
    }
}
