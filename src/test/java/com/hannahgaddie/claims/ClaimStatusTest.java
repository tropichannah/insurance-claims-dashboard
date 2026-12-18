package com.hannahgaddie.claims;

import com.hannahgaddie.claims.model.ClaimStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Unit tests for the claim lifecycle state machine. */
class ClaimStatusTest {

    @Test
    void happyPathTransitionsAreAllowed() {
        assertTrue(ClaimStatus.SUBMITTED.canTransitionTo(ClaimStatus.IN_REVIEW));
        assertTrue(ClaimStatus.IN_REVIEW.canTransitionTo(ClaimStatus.APPROVED));
        assertTrue(ClaimStatus.IN_REVIEW.canTransitionTo(ClaimStatus.DENIED));
        assertTrue(ClaimStatus.APPROVED.canTransitionTo(ClaimStatus.PAID));
    }

    @Test
    void skippingReviewIsNotAllowed() {
        // A claim can never jump straight from filing to a decision or payment.
        assertFalse(ClaimStatus.SUBMITTED.canTransitionTo(ClaimStatus.APPROVED));
        assertFalse(ClaimStatus.SUBMITTED.canTransitionTo(ClaimStatus.PAID));
        assertFalse(ClaimStatus.IN_REVIEW.canTransitionTo(ClaimStatus.PAID));
    }

    @Test
    void finalStatesHaveNoOutgoingTransitions() {
        assertTrue(ClaimStatus.DENIED.allowedNext().isEmpty());
        assertTrue(ClaimStatus.PAID.allowedNext().isEmpty());
    }

    @Test
    void labelsRoundTrip() {
        assertEquals(ClaimStatus.IN_REVIEW, ClaimStatus.fromLabel("In Review"));
        assertEquals("In Review", ClaimStatus.IN_REVIEW.label());
    }

    @Test
    void unknownLabelIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> ClaimStatus.fromLabel("Pending-ish"));
    }
}
