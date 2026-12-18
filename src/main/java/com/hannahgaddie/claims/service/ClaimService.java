package com.hannahgaddie.claims.service;

import com.hannahgaddie.claims.model.Claim;
import com.hannahgaddie.claims.model.ClaimStatus;
import com.hannahgaddie.claims.model.DashboardStats;
import com.hannahgaddie.claims.model.StatusHistoryEntry;
import com.hannahgaddie.claims.repository.ClaimRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Business rules for claims. The controller stays thin (HTTP in/out);
 * everything that must always be true — legal status transitions,
 * amount validation, audit-history writes — lives here so it can be
 * unit-tested without HTTP.
 */
@Service
public class ClaimService {

    private final ClaimRepository repository;

    public ClaimService(ClaimRepository repository) {
        this.repository = repository;
    }

    public List<Claim> listClaims(String search, String status, String claimType) {
        return repository.findClaims(search, status, claimType);
    }

    public Claim getClaim(long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ClaimNotFoundException(id));
    }

    public List<StatusHistoryEntry> history(long claimId) {
        getClaim(claimId); // 404 before returning an empty history
        return repository.historyForClaim(claimId);
    }

    public List<Map<String, Object>> listPolicies() {
        return repository.listPolicies();
    }

    public DashboardStats stats() {
        return repository.stats();
    }

    /**
     * File a new claim. The claim type is taken from the policy's
     * product line (a disability policy produces disability claims),
     * which keeps the two from ever disagreeing.
     */
    @Transactional
    public Claim createClaim(long policyId, BigDecimal amountClaimed, String description) {
        if (!repository.policyExists(policyId)) {
            throw new IllegalArgumentException("Policy " + policyId + " does not exist");
        }
        if (amountClaimed == null || amountClaimed.signum() <= 0) {
            throw new IllegalArgumentException("Amount claimed must be greater than zero");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Description is required");
        }
        if (description.length() > 500) {
            throw new IllegalArgumentException("Description must be 500 characters or fewer");
        }

        String claimType = repository.productLineForPolicy(policyId);
        long id = repository.insertClaim(
                repository.nextClaimNumber(), policyId, claimType,
                amountClaimed, LocalDate.now(), description.trim());
        repository.insertHistory(id, null, ClaimStatus.SUBMITTED.label(), "Claim filed");
        return getClaim(id);
    }

    /**
     * Advance a claim through its lifecycle.
     *
     * <ul>
     *   <li>The transition must be legal (see {@link ClaimStatus}).</li>
     *   <li>Approving requires an approved amount between zero and the
     *       amount claimed — you cannot approve more than was claimed.</li>
     *   <li>The status change and its audit-history row are written in
     *       one transaction, so the history can never miss a change.</li>
     * </ul>
     */
    @Transactional
    public Claim changeStatus(long claimId, String newStatusLabel,
                              BigDecimal amountApproved, String note) {
        Claim claim = getClaim(claimId);
        ClaimStatus current = ClaimStatus.fromLabel(claim.status());
        ClaimStatus next = ClaimStatus.fromLabel(newStatusLabel);

        if (!current.canTransitionTo(next)) {
            throw new IllegalStateException(
                    "Cannot move a claim from " + current.label() + " to " + next.label()
                            + ". Allowed next: " + allowedLabels(current));
        }
        if (next == ClaimStatus.APPROVED) {
            if (amountApproved == null || amountApproved.signum() < 0) {
                throw new IllegalArgumentException(
                        "An approved amount is required when approving a claim");
            }
            if (amountApproved.compareTo(claim.amountClaimed()) > 0) {
                throw new IllegalArgumentException(
                        "Approved amount cannot exceed the amount claimed ("
                                + claim.amountClaimed() + ")");
            }
        }

        repository.updateStatus(claimId, next.label(),
                next == ClaimStatus.APPROVED ? amountApproved : null);
        repository.insertHistory(claimId, current.label(), next.label(),
                note == null || note.isBlank() ? null : note.trim());
        return getClaim(claimId);
    }

    private String allowedLabels(ClaimStatus status) {
        if (status.allowedNext().isEmpty()) {
            return "none (final state)";
        }
        return String.join(", ",
                status.allowedNext().stream().map(ClaimStatus::label).toList());
    }

    /** Thrown when a claim id does not exist; mapped to HTTP 404. */
    public static class ClaimNotFoundException extends RuntimeException {
        public ClaimNotFoundException(long id) {
            super("Claim " + id + " not found");
        }
    }
}
