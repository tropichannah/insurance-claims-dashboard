package com.hannahgaddie.claims.controller;

import com.hannahgaddie.claims.model.Claim;
import com.hannahgaddie.claims.model.DashboardStats;
import com.hannahgaddie.claims.model.StatusHistoryEntry;
import com.hannahgaddie.claims.service.ClaimService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * JSON REST API for the dashboard.
 *
 * <pre>
 * GET    /api/claims?search=&amp;status=&amp;type=   list / search / filter
 * GET    /api/claims/{id}                        one claim
 * GET    /api/claims/{id}/history                audit trail
 * POST   /api/claims                             file a claim (201)
 * PUT    /api/claims/{id}/status                 advance status
 * GET    /api/stats                              dashboard KPIs + charts
 * GET    /api/policies                           policies for the form
 * </pre>
 *
 * Status codes: 200 OK, 201 Created, 400 invalid input,
 * 404 unknown claim, 409 illegal status transition.
 */
@RestController
@RequestMapping("/api")
public class ClaimController {

    private final ClaimService service;

    public ClaimController(ClaimService service) {
        this.service = service;
    }

    @GetMapping("/claims")
    public List<Claim> listClaims(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String type) {
        return service.listClaims(search, status, type);
    }

    @GetMapping("/claims/{id}")
    public Claim getClaim(@PathVariable long id) {
        return service.getClaim(id);
    }

    @GetMapping("/claims/{id}/history")
    public List<StatusHistoryEntry> history(@PathVariable long id) {
        return service.history(id);
    }

    @PostMapping("/claims")
    public ResponseEntity<Claim> createClaim(@RequestBody CreateClaimRequest request) {
        if (request.policyId() == null) {
            throw new IllegalArgumentException("policyId is required");
        }
        Claim created = service.createClaim(
                request.policyId(), request.amountClaimed(), request.description());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/claims/{id}/status")
    public Claim changeStatus(@PathVariable long id,
                              @RequestBody StatusChangeRequest request) {
        if (request.status() == null || request.status().isBlank()) {
            throw new IllegalArgumentException("status is required");
        }
        return service.changeStatus(id, request.status(),
                request.amountApproved(), request.note());
    }

    @GetMapping("/stats")
    public DashboardStats stats() {
        return service.stats();
    }

    @GetMapping("/policies")
    public List<Map<String, Object>> policies() {
        return service.listPolicies();
    }

    public record CreateClaimRequest(Long policyId, BigDecimal amountClaimed,
                                     String description) {
    }

    public record StatusChangeRequest(String status, BigDecimal amountApproved,
                                      String note) {
    }

    // ---- Error mapping: one consistent JSON shape for every failure ----

    @ExceptionHandler(ClaimService.ClaimNotFoundException.class)
    public ResponseEntity<Map<String, String>> notFound(
            ClaimService.ClaimNotFoundException ex) {
        return error(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException ex) {
        return error(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> conflict(IllegalStateException ex) {
        return error(HttpStatus.CONFLICT, ex.getMessage());
    }

    private ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }
}
