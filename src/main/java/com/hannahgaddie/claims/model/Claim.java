package com.hannahgaddie.claims.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A claim joined with its policy and policyholder, in the shape the
 * dashboard and API return. Using a record keeps the model immutable;
 * state changes go through the service layer, which validates the
 * transition and writes the audit-history row.
 */
public record Claim(
        long id,
        String claimNumber,
        long policyId,
        String policyNumber,
        String policyholderName,
        String claimType,
        String status,
        BigDecimal amountClaimed,
        BigDecimal amountApproved,
        LocalDate dateFiled,
        LocalDate dateDecided,
        String description
) {
}
