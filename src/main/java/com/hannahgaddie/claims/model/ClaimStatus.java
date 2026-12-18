package com.hannahgaddie.claims.model;

import java.util.Map;
import java.util.Set;

/**
 * The claim lifecycle and the legal transitions between states.
 *
 * <pre>
 * Submitted ──▶ In Review ──▶ Approved ──▶ Paid
 *                  │
 *                  └────────▶ Denied
 * </pre>
 *
 * Keeping the transition rules in one enum means the API, the service
 * layer, and the tests all enforce exactly the same workflow, and an
 * illegal jump (for example Submitted straight to Paid) is rejected
 * before it can corrupt the audit history.
 */
public enum ClaimStatus {
    SUBMITTED("Submitted"),
    IN_REVIEW("In Review"),
    APPROVED("Approved"),
    DENIED("Denied"),
    PAID("Paid");

    private final String label;

    ClaimStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    private static final Map<ClaimStatus, Set<ClaimStatus>> ALLOWED = Map.of(
            SUBMITTED, Set.of(IN_REVIEW),
            IN_REVIEW, Set.of(APPROVED, DENIED),
            APPROVED, Set.of(PAID),
            DENIED, Set.of(),
            PAID, Set.of()
    );

    public boolean canTransitionTo(ClaimStatus next) {
        return ALLOWED.getOrDefault(this, Set.of()).contains(next);
    }

    public Set<ClaimStatus> allowedNext() {
        return ALLOWED.getOrDefault(this, Set.of());
    }

    /** Parse the human-readable label stored in the database / sent by the API. */
    public static ClaimStatus fromLabel(String label) {
        for (ClaimStatus status : values()) {
            if (status.label.equalsIgnoreCase(label.trim())) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown claim status: " + label);
    }
}
