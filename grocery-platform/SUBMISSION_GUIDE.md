# Review 2 — Submission Guide (24SDCS03A SOA [Adv])

## A. What YOU must do (cannot be done by code)

1. **MOOCs (10 marks):** finish **more than 90 %** of the assigned MOOCs, download every completion certificate, and
   **upload the proof in the LMS** (the rubric says submitted proof is required for 8 and 10 marks). Nothing in this
   project can do this for you — check the LMS for the exact list and deadline.
2. Install PostgreSQL (or `docker compose up -d`) and remember the `postgres` password.
3. Set it in the console you use for Maven: Windows `set DB_PASSWORD=yourpassword`, Linux/macOS `export DB_PASSWORD=yourpassword`.
4. Run `mvn clean install` (builds + runs ALL tests) and fix anything that fails on your machine — I could not run Maven
   in my environment, so the code and tests were reviewed statically but not executed. Paste any error to me and I will fix it.
5. Start everything (`scripts\start-all.bat`) and run `scripts\e2e-demo.ps1` once; keep the PASS output for your demo.
6. Take screenshots for the report: Eureka dashboard (6 services UP), `mvn test` summary, JaCoCo report
   (`*/target/site/jacoco/index.html`), the e2e PASS list, the web UI.
7. Be ready to explain *why* each feature exists (see section C).

## B. Rubric -> where the evidence is

| Rubric item (10-mark descriptor) | What was done | Evidence / demo |
|---|---|---|
| **1. Microservices, discovery & configuration** — complete modular services, reliable discovery, proper configuration, robust error handling | 4 independent services (database-per-service on PostgreSQL), Eureka with health checks, **Config Server** for shared config, env-var based settings, consistent JSON error model + global handlers in every service | Eureka UI `:8761`, `http://localhost:8888/user-service/default`, `/actuator/health`, README §8–9 |
| **3. JWT authentication & security** — token validation, protected endpoints, role-based access, appropriate error handling | HS256 + issuer + expiry validation, BCrypt, admin-code protected admin registration, `@PreAuthorize` roles (ADMIN / CUSTOMER / SERVICE), object-level checks (own orders/profile), JSON 401/403 with reasons, service-to-service token | `JwtUtilTest`, `JwtAuthFilterTest`, `AuthFlowIntegrationTest`, e2e §1,2,5 |
| **4. API Gateway & service integration** — secure routing, fully integrated, error handling | Gateway verifies JWT before routing, blocks internal endpoints, circuit breaker + JSON fallback (503), GET retry, request-id header, restricted CORS, discovery-locator disabled (only explicit routes), Feign + load-balancing via Eureka | `JwtAuthGlobalFilterTest`, e2e §2, stop a service and call its route -> JSON 503 |
| **5. Testing, validation & demonstration** — all test cases, positive + negative, comprehensive, end-to-end demo | ~130 unit + integration tests across 6 modules, positive and negative paths, JaCoCo coverage, scripted end-to-end demo (30 checks) | `mvn test`, README §6 table, `scripts/e2e-demo.*` |
| **6. MOOCs** | — | **You** (section A.1) |

## C. Viva questions you should be able to answer

- Why does PostgreSQL need `DatabaseBootstrap`? (no `createDatabaseIfNotExist`)
- Why validate the JWT at the gateway **and** in each service? (defence in depth)
- Why does order-service use a `ROLE_SERVICE` token instead of forwarding the customer's token?
- What stops two customers buying the last item at the same time? (`SELECT … FOR UPDATE` row lock + transaction)
- What happens when inventory-service is down during checkout? (reservations rolled back, 409/503 JSON, cart kept)
- Difference between 401 and 403 here?
- Why is `ddl-auto: update` not for production? (Flyway/Liquibase)
- What does the circuit breaker do when a service keeps failing?

## D. Live-demo script (5 minutes)

1. Eureka dashboard — all services UP.
2. Open `http://localhost:8080/index.html`, register customer + admin (admin asks for the code).
3. Admin adds a product + stock; customer adds to cart and orders; show stock decreased.
4. Order more than stock -> clear 409 message; stock unchanged.
5. Run `scripts\e2e-demo.ps1` — show PASS list incl. 401/403 cases.
6. Stop `product-service` window, open Shop -> friendly 503 from the circuit breaker; restart it, recovers.
7. Show `mvn test` result and the JaCoCo report.
