package com.hannahgaddie.claims.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Everything the dashboard header and charts need, computed in SQL
 * (COUNT / SUM / AVG / GROUP BY) rather than in Java, so the numbers
 * stay correct and fast as the dataset grows.
 */
public record DashboardStats(
        long totalClaims,
        long pendingReview,
        double approvalRatePercent,
        BigDecimal totalPaid,
        BigDecimal averageClaimAmount,
        Map<String, Long> claimsByStatus,
        Map<String, Long> claimsByType,
        List<MonthCount> claimsByMonth
) {
    public record MonthCount(String month, long count) {
    }
}
