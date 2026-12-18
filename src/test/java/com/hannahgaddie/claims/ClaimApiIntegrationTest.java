package com.hannahgaddie.claims;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests against the real app + seeded H2 database.
 * Each test runs in a transaction that rolls back, so tests can
 * create and mutate claims without affecting each other.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ClaimApiIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void seedDataLoadsAndStatsAreComputed() throws Exception {
        mvc.perform(get("/api/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalClaims").value(52))
                .andExpect(jsonPath("$.pendingReview").value(22))
                .andExpect(jsonPath("$.approvalRatePercent").value(greaterThan(0.0)))
                .andExpect(jsonPath("$.claimsByStatus.Paid").value(16))
                .andExpect(jsonPath("$.claimsByMonth").isArray());
    }

    @Test
    void filterByStatusAndType() throws Exception {
        mvc.perform(get("/api/claims").param("status", "Paid"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(16)))
                .andExpect(jsonPath("$[0].status").value("Paid"));

        mvc.perform(get("/api/claims").param("type", "Disability"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].claimType").value("Disability"));
    }

    @Test
    void searchMatchesPolicyholderName() throws Exception {
        mvc.perform(get("/api/claims").param("search", "Patel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].policyholderName").value(
                        org.hamcrest.Matchers.containsString("Patel")));
    }

    @Test
    void unknownClaimReturns404() throws Exception {
        mvc.perform(get("/api/claims/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void fullLifecycleWritesAuditHistory() throws Exception {
        // File a claim
        MvcResult created = mvc.perform(post("/api/claims")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"policyId": 1, "amountClaimed": 5000,
                                 "description": "Integration test claim"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("Submitted"))
                .andReturn();
        String body = created.getResponse().getContentAsString();
        long id = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));

        // Submitted -> In Review -> Approved -> Paid
        mvc.perform(put("/api/claims/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"In Review\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("In Review"));

        mvc.perform(put("/api/claims/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"Approved\", \"amountApproved\": 4500}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amountApproved").value(4500))
                .andExpect(jsonPath("$.dateDecided").exists());

        mvc.perform(put("/api/claims/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"Paid\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("Paid"));

        // History has one row per step, in order
        mvc.perform(get("/api/claims/" + id + "/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[0].toStatus").value("Submitted"))
                .andExpect(jsonPath("$[3].toStatus").value("Paid"));
    }

    @Test
    void illegalTransitionReturns409() throws Exception {
        // Claim 1 is seeded; find a Submitted one via the filter instead of
        // assuming an id, then try to pay it without review.
        MvcResult submitted = mvc.perform(get("/api/claims").param("status", "Submitted"))
                .andExpect(status().isOk())
                .andReturn();
        String body = submitted.getResponse().getContentAsString();
        long id = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));

        mvc.perform(put("/api/claims/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"Paid\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void validationRejectsBadInput() throws Exception {
        // Negative amount
        mvc.perform(post("/api/claims")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"policyId": 1, "amountClaimed": -5,
                                 "description": "Bad amount"}
                                """))
                .andExpect(status().isBadRequest());

        // Unknown policy
        mvc.perform(post("/api/claims")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"policyId": 999999, "amountClaimed": 100,
                                 "description": "No such policy"}
                                """))
                .andExpect(status().isBadRequest());

        // Approving more than was claimed
        MvcResult inReview = mvc.perform(get("/api/claims").param("status", "In Review"))
                .andReturn();
        String body = inReview.getResponse().getContentAsString();
        long id = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));
        mvc.perform(put("/api/claims/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"Approved\", \"amountApproved\": 99999999}"))
                .andExpect(status().isBadRequest());
    }
}
