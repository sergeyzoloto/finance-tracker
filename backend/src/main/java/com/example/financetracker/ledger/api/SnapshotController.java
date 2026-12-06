package com.example.financetracker.ledger.api;

import com.example.financetracker.ledger.access.LedgerAccess;
import com.example.financetracker.ledger.access.LedgerScope;
import com.example.financetracker.ledger.family.FamilyRestorePlanner;
import com.example.financetracker.ledger.family.FamilySwitch;
import com.example.financetracker.ledger.history.RestorePlanner;
import com.example.financetracker.ledger.history.RestoreService;
import com.example.financetracker.ledger.history.SnapshotService;
import com.example.financetracker.ledger.history.SnapshotService.SnapshotPage;
import com.example.financetracker.ledger.history.SnapshotService.SnapshotView;
import com.example.financetracker.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Snapshots of the caller's personal ledger (ADR 0006, HIST-4 part 1), for its owner only, and of a family budget, for
 * its ACTIVE members (HIST-5, ADR 0006 section 16).
 */
@RestController
@RequestMapping("/api")
class SnapshotController {

    /** @param name optional; trimmed, 1 to 80 characters; absent or blank is the date and time */
    record NewSnapshot(String name) {
    }

    /**
     * @param atRevision the personal ledger's revision the preview was made at (D-1222); enough only for a restore that
     *        covers the personal ledger alone
     * @param atRevisions each ledger's revision the preview was made at, as the preview answers it (D-1313, D-1362);
     *        decides when both are sent
     */
    record RestoreRequest(Long atRevision, java.util.Map<Long, Long> atRevisions) {
    }

    private final SnapshotService snapshots;
    private final LedgerAccess access;
    private final FamilySwitch family;
    private final RestorePlanner restores;
    private final RestoreService restoring;

    SnapshotController(SnapshotService snapshots, LedgerAccess access, FamilySwitch family,
            RestorePlanner restores, RestoreService restoring) {
        this.restores = restores;
        this.restoring = restoring;
        this.snapshots = snapshots;
        this.access = access;
        this.family = family;
    }

    @PostMapping("/snapshots")
    @ResponseStatus(HttpStatus.CREATED)
    SnapshotView create(LedgerScope personal, @RequestBody(required = false) NewSnapshot body) {
        return snapshots.create(personal, body == null ? null : body.name());
    }

    /** Newest first, offset paging. */
    @GetMapping("/snapshots")
    SnapshotPage list(LedgerScope personal, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return snapshots.list(personal, page, size);
    }

    @GetMapping("/snapshots/{id}")
    SnapshotView get(LedgerScope personal, @PathVariable long id) {
        return snapshots.get(personal, id);
    }

    /**
     * A family budget's own snapshot (HIST-5 part a, D-1457, D-1464), taken by any ACTIVE member, with the acceptance
     * switch on or off; unknown for anyone else and with the family switch off.
     */
    @PostMapping("/family-ledgers/{ledgerId}/snapshots")
    @ResponseStatus(HttpStatus.CREATED)
    SnapshotView createFamily(CurrentUser user, HttpServletRequest request, @PathVariable long ledgerId,
            @RequestBody(required = false) NewSnapshot body) throws NoResourceFoundException {
        return snapshots.createFamily(familyScope(user, request, ledgerId), body == null ? null : body.name());
    }

    /** A family budget's snapshots, newest first, offset paging as the personal list (D-1465). */
    @GetMapping("/family-ledgers/{ledgerId}/snapshots")
    SnapshotPage listFamily(CurrentUser user, HttpServletRequest request, @PathVariable long ledgerId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) throws NoResourceFoundException {
        return snapshots.listFamily(familyScope(user, request, ledgerId), page, size);
    }

    /** One of a family budget's snapshots with its counts; another ledger's snapshot is unknown (D-1465). */
    @GetMapping("/family-ledgers/{ledgerId}/snapshots/{id}")
    SnapshotView getFamily(CurrentUser user, HttpServletRequest request, @PathVariable long ledgerId,
            @PathVariable long id) throws NoResourceFoundException {
        return snapshots.getFamily(familyScope(user, request, ledgerId), id);
    }

    /** The read-only plan of restoring this snapshot (HIST-4 part 2a): nothing is written, blockers say what would stop it. */
    @PostMapping("/snapshots/{id}/restore-preview")
    RestorePlanner.Preview restorePreview(LedgerScope personal, @PathVariable long id) {
        return restores.ofSnapshot(personal, id).preview();
    }

    /**
     * The read-only plan of restoring a family budget's own snapshot (HIST-5 part b): any ACTIVE member, acceptance on or
     * off; every record of the budget compared with its state at the snapshot, whoever changed it. Unknown for anyone
     * else, and for another ledger's snapshot.
     */
    @PostMapping("/family-ledgers/{ledgerId}/snapshots/{id}/restore-preview")
    FamilyRestorePlanner.FamilySnapshotPreview familyRestorePreview(CurrentUser user, HttpServletRequest request,
            @PathVariable long ledgerId, @PathVariable long id) throws NoResourceFoundException {
        return restores.ofFamilySnapshot(familyScope(user, request, ledgerId), id);
    }

    /**
     * Restores this snapshot, the whole book, all or nothing (HIST-4 parts 2b and c): 400 without a revision, 409
     * {@code RESTORE_STALE} if a ledger moved past the preview's revisions, 422 with the preview's blockers if the plan
     * is refused.
     */
    @PostMapping("/snapshots/{id}/restore")
    RestoreService.Result restore(LedgerScope personal, @PathVariable long id, @RequestBody RestoreRequest body) {
        return restoring.restore(personal, id, body.atRevision(), body.atRevisions());
    }

    /**
     * Restores a family budget's own snapshot (HIST-5 part c): any ACTIVE member, with acceptance on (else 409
     * {@code FAMILY_ACCEPTANCE_OFF}); 404 for an unknown snapshot or another ledger's before any other refusal; 409
     * {@code RESTORE_STALE} if the budget moved past the preview's {@code revision} (sent as {@code atRevision}); 422
     * with the preview's blockers; 409 {@code FAMILY_PENDING_CHANGES} while the caller has changes to accept there.
     */
    @PostMapping("/family-ledgers/{ledgerId}/snapshots/{id}/restore")
    RestoreService.Result familyRestore(CurrentUser user, HttpServletRequest request, @PathVariable long ledgerId,
            @PathVariable long id, @RequestBody(required = false) RestoreRequest body) throws NoResourceFoundException {
        return restoring.restoreFamilySnapshot(familyScope(user, request, ledgerId), id,
                body == null ? null : body.atRevision());
    }

    /** A refused plan: the rules' problem with the preview's blockers, nothing written. */
    @ExceptionHandler(RestoreService.BlockedException.class)
    org.springframework.http.ResponseEntity<ProblemDetail> blocked(RestoreService.BlockedException e) {
        return blockedProblem(e);
    }

    /** A refused family snapshot's plan: the same problem, with the family preview's blockers and counts. */
    @ExceptionHandler(RestoreService.FamilyBlockedException.class)
    org.springframework.http.ResponseEntity<ProblemDetail> familyBlocked(RestoreService.FamilyBlockedException e) {
        return problem("The family budget's rules are broken", e.preview().blockers(), e.preview().counts());
    }

    /** The 422 of a refused restore, also a version's (HIST-4 part d-1, D-1237). */
    static org.springframework.http.ResponseEntity<ProblemDetail> blockedProblem(RestoreService.BlockedException e) {
        // The personal blockers and every family budget's (HIST-4 part b, D-1352).
        return problem("The ledger's rules are broken", e.preview().allBlockers(), e.preview().counts());
    }

    private static org.springframework.http.ResponseEntity<ProblemDetail> problem(String title,
            java.util.List<RestorePlanner.Blocker> blockers, Object counts) {
        java.util.List<String> violations = blockers.stream().map(RestorePlanner.Blocker::message).toList();
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY,
                "The restore is blocked: " + String.join("; ", violations) + ".");
        problem.setTitle(title);
        problem.setProperty("violations", violations);
        problem.setProperty("restorable", false);
        problem.setProperty("blockers", blockers);
        problem.setProperty("counts", counts);
        return org.springframework.http.ResponseEntity.unprocessableEntity().body(problem);
    }

    private LedgerScope familyScope(CurrentUser user, HttpServletRequest request, long ledgerId)
            throws NoResourceFoundException {
        if (!family.enabled()) {
            throw new NoResourceFoundException(HttpMethod.valueOf(request.getMethod()),
                    request.getRequestURI().substring(1));
        }
        return access.member(user.id(), ledgerId);
    }
}
