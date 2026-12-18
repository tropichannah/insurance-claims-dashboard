# Insurance Claims Dashboard

A claims operations dashboard I built to practice the stack insurance
technology teams use every day: **Java, Spring Boot, and SQL**, with a
relational database design, a REST API, and a working web frontend.

> Personal project. All people, policies, and claims are synthetic demo
> data — no real company or customer data is used anywhere.

## Why I built this

I'm a Computer Science graduate (Georgia State University, 2026) with
3 years of Java and SQL experience, applying to software engineering
roles in insurance. Rather than only listing coursework, I wanted a
project that shows how I'd model a real business domain: policyholders
own policies, policies generate claims, and every claim decision needs
an audit trail. This dashboard is that project, end to end.

## Features

- **KPI cards** — total claims, pending review, approval rate, total
  paid, and average claim amount, all aggregated in SQL.
- **Charts** — claims by status and claims filed by month, drawn on
  canvas with no chart library.
- **Search & filter** — find claims by claim number, policy number, or
  policyholder name; filter by status and claim type
  (Disability, Life, Accident, Critical Illness).
- **Claim detail view** — full claim information plus its complete
  status history timeline.
- **Status workflow** — advance claims through a validated lifecycle
  (`Submitted → In Review → Approved → Paid`, or `Denied`). Illegal
  transitions are rejected by the server with HTTP 409.
- **File a claim** — create a claim against an active policy; the claim
  type is derived from the policy's product line so they can't disagree.
- **Audit history** — every status change writes an append-only row to
  `claim_status_history` in the same transaction as the change itself.

## Screenshots

<!-- Add screenshots here after running the app:
     1. mvn spring-boot:run
     2. Open http://localhost:8080
     3. Save captures as docs/screenshots/dashboard.png and
        docs/screenshots/claim-detail.png, then uncomment below.
![Dashboard](docs/screenshots/dashboard.png)
![Claim detail](docs/screenshots/claim-detail.png)
-->

Screenshots will be added from a local run; see the comment above for
how to capture them.

## Tech stack

| Layer | Choice | Why |
|---|---|---|
| Language | Java 21 | My strongest language (3 years) |
| Framework | Spring Boot 3.3 | Industry-standard for Java services |
| Database | H2 (MySQL-compatibility mode), seeded on startup | Zero-setup local runs; schema is portable SQL |
| Data access | Spring JdbcTemplate, explicit SQL | Joins/aggregates stay visible and explainable |
| Frontend | HTML, CSS, vanilla JavaScript | No build step; every API call is easy to trace |
| Tests | JUnit 5 + MockMvc integration tests | Real app + real seeded database |

## Architecture

```mermaid
flowchart LR
    Browser["Dashboard UI<br/>(static HTML/CSS/JS)"] -->|fetch JSON| API["REST API<br/>ClaimController"]
    API --> Service["ClaimService<br/>workflow + validation rules"]
    Service --> Repo["ClaimRepository<br/>explicit SQL / JdbcTemplate"]
    Repo --> DB[("Relational DB<br/>policyholders · policies<br/>claims · claim_status_history")]
```

## Database schema

```mermaid
erDiagram
    POLICYHOLDERS ||--o{ POLICIES : owns
    POLICIES ||--o{ CLAIMS : generates
    CLAIMS ||--o{ CLAIM_STATUS_HISTORY : "audited by"
    POLICYHOLDERS {
        bigint id PK
        string first_name
        string last_name
        string email UK
        string state
    }
    POLICIES {
        bigint id PK
        string policy_number UK
        bigint policyholder_id FK
        string product_line
        decimal coverage_amount
        decimal premium_monthly
        date effective_date
        string status
    }
    CLAIMS {
        bigint id PK
        string claim_number UK
        bigint policy_id FK
        string claim_type
        string status
        decimal amount_claimed
        decimal amount_approved
        date date_filed
        date date_decided
    }
    CLAIM_STATUS_HISTORY {
        bigint id PK
        bigint claim_id FK
        string from_status
        string to_status
        string note
        timestamp changed_at
    }
```

Design notes:

- Foreign keys, `CHECK` constraints (positive amounts, valid statuses),
  and unique business keys (`policy_number`, `claim_number`, email)
  enforce integrity in the database, not just in Java.
- Indexes cover the dashboard's hot paths: filter by status/type/date,
  claims per policy, and history lookup per claim.
- `claim_status_history` is append-only. The `claims` row holds the
  current state for fast reads; the history table answers
  "how did this claim get here?" — the same pattern real claims
  systems use for compliance.
- Seed data: 20 policyholders, 25 policies, 52 claims across all five
  statuses and four product lines, 140 history rows
  (`src/main/resources/db/data.sql`).

## Run it

Prerequisites: **Java 21** and **Maven 3.9+**.

```bash
mvn spring-boot:run
```

Then open <http://localhost:8080>. The database is created and seeded
automatically on startup; restarting resets the demo data.

Run the tests (12 tests: lifecycle unit tests + full API integration
tests against the seeded database):

```bash
mvn test
```

Or build and run the executable jar:

```bash
mvn package
java -jar target/insurance-claims-dashboard-1.0.0.jar
```

## API

| Method | Endpoint | Description | Success |
|---|---|---|---|
| GET | `/api/claims?search=&status=&type=` | List / search / filter claims | 200 |
| GET | `/api/claims/{id}` | One claim with policy + holder | 200 |
| GET | `/api/claims/{id}/history` | Audit trail for a claim | 200 |
| POST | `/api/claims` | File a claim `{policyId, amountClaimed, description}` | 201 |
| PUT | `/api/claims/{id}/status` | Advance status `{status, amountApproved?, note?}` | 200 |
| GET | `/api/stats` | KPI + chart aggregates | 200 |
| GET | `/api/policies` | Active policies for the claim form | 200 |

Errors return one consistent JSON shape, `{"error": "..."}`, with
**400** for invalid input, **404** for an unknown claim, and **409**
for an illegal status transition.

Example:

```bash
curl -X POST http://localhost:8080/api/claims \
  -H 'Content-Type: application/json' \
  -d '{"policyId": 1, "amountClaimed": 5000, "description": "Recovery after surgery"}'
```

## Design decisions I can explain

1. **State machine for the claim lifecycle.** Legal transitions live in
   one enum (`ClaimStatus`), so the API, service, and tests enforce the
   same workflow and a claim can never jump from Submitted to Paid.
2. **Explicit SQL over an ORM.** I wanted the joins, `GROUP BY`
   aggregates, and indexes visible — and to show the SQL skills the
   roles I'm applying to ask for. All queries use bound parameters,
   never string concatenation, to prevent SQL injection.
3. **Validation in the service layer, integrity in the database.**
   Rules like "approved amount can't exceed claimed amount" are checked
   in Java with clear error messages, while `CHECK`/`FK`/`UNIQUE`
   constraints guarantee the data stays valid even if a future client
   bypasses the API.
4. **Transactions for auditability.** A status change and its history
   row commit together or not at all, so the audit trail can never
   silently miss a decision.
5. **Zero-dependency frontend.** Vanilla JS + canvas charts keep the
   project runnable with one command and make every request traceable
   while I was learning the API contract.

## What I learned

- Modeling a domain with real constraints beats modeling tables first:
  deciding that claim type derives from the policy's product line
  removed a whole class of inconsistent data.
- Aggregating in SQL (`COUNT`, `SUM`, `AVG`, `GROUP BY`) is simpler and
  faster than pulling rows into Java to count them.
- Integration tests against the real seeded database caught issues
  (like a non-portable date function) that unit tests alone would miss.

## Future improvements

- Swap H2 for MySQL/PostgreSQL with a persistent volume and Flyway
  migrations (the schema is already portable SQL).
- Authentication and role-based access (examiner vs. manager approvals).
- Pagination and server-side sorting for large claim volumes.
- Document attachments for claim evidence, with virus scanning.
- A C#/.NET port of the API to compare the two stacks hands-on.

## License

MIT — see [LICENSE](LICENSE).
