package com.hannahgaddie.claims.repository;

import com.hannahgaddie.claims.model.Claim;
import com.hannahgaddie.claims.model.DashboardStats;
import com.hannahgaddie.claims.model.StatusHistoryEntry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * All database access for claims, written with explicit SQL through
 * Spring's JdbcTemplate. I chose explicit SQL over an ORM for this
 * project so the joins, aggregates, and indexes are visible and
 * explainable — the same SQL skills the role asks for.
 *
 * <p>Every query uses bound parameters ({@code ?}); user input is
 * never concatenated into SQL, which prevents SQL injection.
 */
@Repository
public class ClaimRepository {

    private final JdbcTemplate jdbc;

    public ClaimRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String CLAIM_SELECT = """
            SELECT c.id, c.claim_number, c.policy_id, p.policy_number,
                   CONCAT(ph.first_name, ' ', ph.last_name) AS policyholder_name,
                   c.claim_type, c.status, c.amount_claimed, c.amount_approved,
                   c.date_filed, c.date_decided, c.description
            FROM claims c
            JOIN policies p       ON p.id = c.policy_id
            JOIN policyholders ph ON ph.id = p.policyholder_id
            """;

    private static final RowMapper<Claim> CLAIM_MAPPER = (rs, rowNum) -> new Claim(
            rs.getLong("id"),
            rs.getString("claim_number"),
            rs.getLong("policy_id"),
            rs.getString("policy_number"),
            rs.getString("policyholder_name"),
            rs.getString("claim_type"),
            rs.getString("status"),
            rs.getBigDecimal("amount_claimed"),
            rs.getBigDecimal("amount_approved"),
            rs.getObject("date_filed", LocalDate.class),
            rs.getObject("date_decided", LocalDate.class),
            rs.getString("description")
    );

    /**
     * Search + filter claims. Any of the filters may be null/blank.
     * The WHERE clause is assembled from fixed fragments only; every
     * value is still passed as a bound parameter.
     */
    public List<Claim> findClaims(String search, String status, String claimType) {
        StringBuilder sql = new StringBuilder(CLAIM_SELECT).append(" WHERE 1 = 1");
        List<Object> params = new ArrayList<>();

        if (status != null && !status.isBlank()) {
            sql.append(" AND c.status = ?");
            params.add(status);
        }
        if (claimType != null && !claimType.isBlank()) {
            sql.append(" AND c.claim_type = ?");
            params.add(claimType);
        }
        if (search != null && !search.isBlank()) {
            sql.append("""
                     AND (LOWER(c.claim_number) LIKE ?
                       OR LOWER(p.policy_number) LIKE ?
                       OR LOWER(ph.first_name) LIKE ?
                       OR LOWER(ph.last_name) LIKE ?)
                    """);
            String like = "%" + search.trim().toLowerCase() + "%";
            params.addAll(List.of(like, like, like, like));
        }
        sql.append(" ORDER BY c.date_filed DESC, c.id DESC");
        return jdbc.query(sql.toString(), CLAIM_MAPPER, params.toArray());
    }

    public Optional<Claim> findById(long id) {
        List<Claim> results = jdbc.query(CLAIM_SELECT + " WHERE c.id = ?", CLAIM_MAPPER, id);
        return results.stream().findFirst();
    }

    public boolean policyExists(long policyId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM policies WHERE id = ?", Integer.class, policyId);
        return count != null && count > 0;
    }

    public String productLineForPolicy(long policyId) {
        return jdbc.queryForObject(
                "SELECT product_line FROM policies WHERE id = ?", String.class, policyId);
    }

    /** Insert a new claim in Submitted status and return its generated id. */
    public long insertClaim(String claimNumber, long policyId, String claimType,
                            BigDecimal amountClaimed, LocalDate dateFiled, String description) {
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO claims (claim_number, policy_id, claim_type, status,
                                        amount_claimed, date_filed, description)
                    VALUES (?, ?, ?, 'Submitted', ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, claimNumber);
            ps.setLong(2, policyId);
            ps.setString(3, claimType);
            ps.setBigDecimal(4, amountClaimed);
            ps.setDate(5, Date.valueOf(dateFiled));
            ps.setString(6, description);
            return ps;
        }, keys);
        return keys.getKey().longValue();
    }

    public String nextClaimNumber() {
        Integer max = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM claims", Integer.class);
        return String.format("CLM-2026-%04d", (max == null ? 0 : max) + 1);
    }

    /**
     * Move a claim to a new status. Approval/payment amounts and the
     * decision date are set here so the row always reflects the latest
     * decision; the full trail lives in claim_status_history.
     */
    public void updateStatus(long claimId, String newStatus, BigDecimal amountApproved) {
        boolean decided = newStatus.equals("Approved") || newStatus.equals("Denied");
        jdbc.update("""
                UPDATE claims
                SET status = ?,
                    amount_approved = COALESCE(?, amount_approved),
                    date_decided = CASE WHEN ? THEN CURRENT_DATE ELSE date_decided END
                WHERE id = ?
                """, newStatus, amountApproved, decided, claimId);
    }

    public void insertHistory(long claimId, String fromStatus, String toStatus, String note) {
        jdbc.update("""
                INSERT INTO claim_status_history (claim_id, from_status, to_status, note)
                VALUES (?, ?, ?, ?)
                """, claimId, fromStatus, toStatus, note);
    }

    public List<StatusHistoryEntry> historyForClaim(long claimId) {
        return jdbc.query("""
                SELECT id, claim_id, from_status, to_status, note, changed_at
                FROM claim_status_history
                WHERE claim_id = ?
                ORDER BY changed_at ASC, id ASC
                """, (rs, rowNum) -> new StatusHistoryEntry(
                rs.getLong("id"),
                rs.getLong("claim_id"),
                rs.getString("from_status"),
                rs.getString("to_status"),
                rs.getString("note"),
                rs.getTimestamp("changed_at").toLocalDateTime()
        ), claimId);
    }

    /** Policies for the "file a claim" dropdown: id, number, holder, product. */
    public List<Map<String, Object>> listPolicies() {
        return jdbc.query("""
                SELECT p.id, p.policy_number, p.product_line,
                       CONCAT(ph.first_name, ' ', ph.last_name) AS policyholder_name
                FROM policies p
                JOIN policyholders ph ON ph.id = p.policyholder_id
                WHERE p.status = 'Active'
                ORDER BY p.policy_number
                """, (rs, rowNum) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", rs.getLong("id"));
            row.put("policyNumber", rs.getString("policy_number"));
            row.put("productLine", rs.getString("product_line"));
            row.put("policyholderName", rs.getString("policyholder_name"));
            return row;
        });
    }

    /** Dashboard KPIs and chart series, aggregated in SQL. */
    public DashboardStats stats() {
        long total = count("SELECT COUNT(*) FROM claims");
        long pending = count(
                "SELECT COUNT(*) FROM claims WHERE status IN ('Submitted', 'In Review')");
        long decidedApproved = count(
                "SELECT COUNT(*) FROM claims WHERE status IN ('Approved', 'Paid')");
        long decided = count(
                "SELECT COUNT(*) FROM claims WHERE status IN ('Approved', 'Paid', 'Denied')");
        double approvalRate = decided == 0 ? 0.0 : (100.0 * decidedApproved / decided);

        BigDecimal totalPaid = jdbc.queryForObject(
                "SELECT COALESCE(SUM(amount_approved), 0) FROM claims WHERE status = 'Paid'",
                BigDecimal.class);
        BigDecimal average = jdbc.queryForObject(
                "SELECT COALESCE(AVG(amount_claimed), 0) FROM claims", BigDecimal.class);

        return new DashboardStats(
                total,
                pending,
                Math.round(approvalRate * 10.0) / 10.0,
                totalPaid,
                average,
                groupCounts("SELECT status, COUNT(*) FROM claims GROUP BY status"),
                groupCounts("SELECT claim_type, COUNT(*) FROM claims GROUP BY claim_type"),
                // EXTRACT is standard SQL (H2/MySQL/PostgreSQL); the
                // "yyyy-MM" label is formatted in Java for portability.
                jdbc.query("""
                        SELECT EXTRACT(YEAR FROM date_filed) AS y,
                               EXTRACT(MONTH FROM date_filed) AS m,
                               COUNT(*) AS n
                        FROM claims
                        GROUP BY EXTRACT(YEAR FROM date_filed),
                                 EXTRACT(MONTH FROM date_filed)
                        ORDER BY y, m
                        """, (rs, rowNum) -> new DashboardStats.MonthCount(
                        String.format("%04d-%02d", rs.getInt("y"), rs.getInt("m")),
                        rs.getLong("n")))
        );
    }

    private long count(String sql) {
        Long value = jdbc.queryForObject(sql, Long.class);
        return value == null ? 0 : value;
    }

    private Map<String, Long> groupCounts(String sql) {
        Map<String, Long> counts = new LinkedHashMap<>();
        jdbc.query(sql, rs -> {
            counts.put(rs.getString(1), rs.getLong(2));
        });
        return counts;
    }
}
