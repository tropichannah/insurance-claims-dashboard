package com.hannahgaddie.claims.model;

import java.time.LocalDateTime;

/** One row from the append-only {@code claim_status_history} audit table. */
public record StatusHistoryEntry(
        long id,
        long claimId,
        String fromStatus,
        String toStatus,
        String note,
        LocalDateTime changedAt
) {
}
