# FreshCart Logistics — Enterprise Automated Grocery Fulfillment Platform
### SOA Programming and Microservices — PS001

A Spring Boot microservices implementation covering every task in the
project brief: independent User / Product / Order / Inventory services,
JWT-secured REST APIs, an API Gateway, Eureka service discovery, Feign-based
load-balanced inter-service calls, and unit/integration tests.

## 1. Architecture

```
                              ┌────────────────────┐
                              │   Eureka Server     │
                              │   (localhost:8761)  │◄── all services register here
                              └─────────▲────────────┘
                                        │ discovery
                    ┌───────────────────┼────────────────────┐
                    │                   │                    │
        ┌───────────▼──────┐  ┌─────────▼─────────┐  ┌───────▼────────┐
Client ─►│   API Gateway     │  │   user-service     │  │ product-service│
        │  (localhost:8080) │──►  (8081) - JWT auth  │  │  (8082) - CRUD │
        └───────────┬───────┘  └────────────────────┘  └───────┬────────┘
                    │                                            │ Feign (lb://)
        ┌───────────▼───────┐        Feign (lb://)      ┌────────▼────────┐
        │   order-service    │───────────────────────────►inventory-service│
        │  (8084) cart+order │                            │ (8083) stock    │
        └────────────────────┘                            └─────────────────┘
```

- **config-server** (`:8888`) — Spring Cloud Config Server; serves the shared JWT secret/expiry, actuator and logging settings from `config-server/src/main/resources/config-repo/` to every service (Task: *externalised configuration*)
- **eureka-server** — service registry (Task: *Enable service discovery using Eureka*)
- **api-gateway** — Spring Cloud Gateway, single entry point at `:8080`: path routing, **JWT verification before routing**, circuit breakers with JSON fallbacks, retries on GET, request-id tracing, internal endpoints blocked (Task: *Configure API Gateway for routing requests*)
- **common-security** — shared `JwtUtil` + `JwtAuthFilter` library used by every resource service
- **user-service** (`:8081`) — register/login, issues JWTs (Task: *Implement JWT-based authentication*)
- **product-service** (`:8082`) — product CRUD, admin-only writes (Task: *Develop CRUD APIs for product management*)
- **inventory-service** (`:8083`) — per-product stock; `/reserve`, `/confirm`, `/release` endpoints (Task: *Handle inventory updates during order processing*)
- **order-service** (`:8084`) — cart + checkout workflow, calls product-service and inventory-service through **Feign clients resolved via Eureka + Spring Cloud LoadBalancer** (Task: *Implement cart and order placement workflow* + *Implement load balancing for services*)

## 2. Prerequisites

- Java 17+
- Maven 3.8+
- **PostgreSQL 14+** on `localhost:5432` (install it, or run `docker compose up -d` using the included `docker-compose.yml`)

Database credentials are read from environment variables (defaults in brackets):

| Variable | Meaning |
|---|---|
| `DB_HOST` (`localhost`) / `DB_PORT` (`5432`) | where PostgreSQL runs |
| `DB_USERNAME` (`postgres`) / `DB_PASSWORD` (`postgres`) | **set `DB_PASSWORD` to the password you chose when installing PostgreSQL** |
| `JWT_SECRET`, `ADMIN_SIGNUP_CODE`, `CONFIG_SERVER_URL`, `EUREKA_URL` | optional overrides |

Windows (same console window you run Maven in): `set DB_PASSWORD=yourpassword`  
Linux/macOS: `export DB_PASSWORD=yourpassword`

Each service owns its own database (database-per-service pattern):

| Service | Database |
|---|---|
| user-service | `freshcart_user` |
| product-service | `freshcart_product` |
| inventory-service | `freshcart_inventory` |
| order-service | `freshcart_order` |

### MySQL -> PostgreSQL: what changed and why it failed before

| Problem when switching | Fix in this project |
|---|---|
| `mysql-connector-j` still on the classpath / `org.postgresql` driver missing | every service `pom.xml` now depends on `org.postgresql:postgresql` |
| JDBC URL still `jdbc:mysql://...:3306` with MySQL-only flags (`createDatabaseIfNotExist`, `useSSL`, `serverTimezone`, `allowPublicKeyRetrieval`) | `jdbc:postgresql://${DB_HOST}:${DB_PORT}/freshcart_xxx`, driver `org.postgresql.Driver` |
| `FATAL: database "freshcart_user" does not exist` — PostgreSQL has **no** `createDatabaseIfNotExist` | `DatabaseBootstrap.ensureDatabase(...)` (in `common-security`) creates the DB at startup; `scripts/init-db.sql` does the same manually |
| `org.hibernate.dialect.MySQLDialect` hard-coded | removed — Hibernate 6 auto-detects `PostgreSQLDialect` |
| `FATAL: password authentication failed for user "postgres"` — default password was MySQL's `root/root` | `DB_USERNAME` / `DB_PASSWORD` environment variables |
| Check-then-update stock with Java `synchronized` | `SELECT ... FOR UPDATE` (pessimistic row lock) in `InventoryRepository.findByProductIdForUpdate` |

Tables use `GenerationType.IDENTITY` (auto-increment in MySQL, `GENERATED BY DEFAULT AS IDENTITY` in PostgreSQL) and the names `users` / `orders` (not the reserved words `user` / `order`), so no entity changes were required.

## 3. Build

From the repo root (builds `common-security` first, since the other modules depend on it):

```bash
mvn clean install
```

## 4. Run

Easiest: `scripts\start-all.bat` (Windows) or `./scripts/start-all.sh` (Linux/macOS).

Manual (separate terminals, in this order):

```bash
# 1) Service registry
cd eureka-server && mvn spring-boot:run
# 2) Central configuration (services still start with defaults if it is down)
cd config-server && mvn spring-boot:run
# 3) Resource services (any order)
cd user-service      && mvn spring-boot:run
cd product-service   && mvn spring-boot:run
cd inventory-service && mvn spring-boot:run
cd order-service     && mvn spring-boot:run
# 4) Gateway last
cd api-gateway && mvn spring-boot:run
```

Check registration at **http://localhost:8761** — `USER-SERVICE`, `PRODUCT-SERVICE`, `INVENTORY-SERVICE`, `ORDER-SERVICE`, `API-GATEWAY` and `CONFIG-SERVER` should be `UP`.
Health: `http://localhost:808x/actuator/health`. Config check: `http://localhost:8888/user-service/default`.

All API calls go through the gateway on **port 8080**.

## 5. End-to-end validation (Task: *Deploy services and validate end-to-end flow*)

**Automated:** `./scripts/e2e-demo.sh` (bash) or `.\scripts\e2e-demo.ps1` (PowerShell) runs ~30 positive and negative checks through the gateway and prints PASS/FAIL for each (auth, 401/403/404/400/409 handling, CRUD, stock reservation + rollback, object-level authorisation).

**Manual curl walkthrough:**

```bash
# --- Register an admin and a customer ---
curl -X POST http://localhost:8080/api/auth/register -H "Content-Type: application/json" -d '{
  "username":"admin1","email":"admin1@freshcart.com","password":"admin123","role":"ADMIN","adminCode":"FRESHCART-ADMIN-2026"}'

curl -X POST http://localhost:8080/api/auth/register -H "Content-Type: application/json" -d '{
  "username":"jaya","email":"jaya@freshcart.com","password":"secret123",
  "fullName":"Jaya Haindavi","address":"12 Riverside Rd"}'

# --- Login (save the returned "token" from each) ---
ADMIN_TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login -H "Content-Type: application/json" \
  -d '{"username":"admin1","password":"admin123"}' | python3 -c "import sys,json;print(json.load(sys.stdin)['token'])")

USER_TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login -H "Content-Type: application/json" \
  -d '{"username":"jaya","password":"secret123"}' | python3 -c "import sys,json;print(json.load(sys.stdin)['token'])")

# --- Admin creates a product ---
PRODUCT=$(curl -s -X POST http://localhost:8080/api/products -H "Authorization: Bearer $ADMIN_TOKEN" \
  -H "Content-Type: application/json" -d '{
  "name":"Organic Bananas","category":"produce","price":2.50,"unit":"dozen","perishable":true}')
echo $PRODUCT
PRODUCT_ID=$(echo $PRODUCT | python3 -c "import sys,json;print(json.load(sys.stdin)['id'])")

# --- Admin stocks the warehouse ---
curl -X POST http://localhost:8080/api/inventory/stock -H "Authorization: Bearer $ADMIN_TOKEN" \
  -H "Content-Type: application/json" -d "{\"productId\":$PRODUCT_ID,\"quantity\":50,\"storeLocation\":\"Dark Store - Guntur\"}"

# --- Customer adds it to their cart ---
curl -X POST http://localhost:8080/api/cart/items -H "Authorization: Bearer $USER_TOKEN" \
  -H "Content-Type: application/json" -d "{\"productId\":$PRODUCT_ID,\"quantity\":3}"

# --- Customer checks out ---
curl -X POST http://localhost:8080/api/orders -H "Authorization: Bearer $USER_TOKEN" \
  -H "Content-Type: application/json" -d '{"deliveryAddress":"12 Riverside Rd"}'

# --- Verify stock was decremented (50 -> 47) ---
curl http://localhost:8080/api/inventory/product/$PRODUCT_ID -H "Authorization: Bearer $USER_TOKEN"
```

If a second customer tries to order more units than remain, `inventory-service`
returns `409 Conflict` and `order-service` automatically releases any stock it
had already reserved for that same checkout — see `OrderService.placeOrder()`.

## 6. Running the tests (Task: *Write unit and integration test cases*)

```bash
mvn test                         # all modules
```
Coverage report per module: `target/site/jacoco/index.html` (JaCoCo). Integration tests use an in-memory H2 database in PostgreSQL mode, so **no running PostgreSQL / Eureka is needed for `mvn test`**.

| Module | Test class | What it proves |
|---|---|---|
| common-security | `JwtUtilTest` | valid token; expired / tampered signature / tampered payload (role escalation) / foreign secret / wrong issuer / garbage rejected; weak secret refused at startup |
| common-security | `JwtAuthFilterTest` | good token authenticates with role + userId; missing, non-Bearer, expired and forged tokens do not authenticate and record a reason |
| common-security | `SecurityErrorHandlersTest` | 401 / 403 are structured JSON |
| user-service | `AuthServiceTest` (unit) | duplicate username/email, BCrypt hashing, admin code required, unknown role, login success + token, no user-enumeration |
| user-service | `AuthFlowIntegrationTest` (integration) | real security filter chain: register/login, validation errors, 401 (none/garbage/expired/forged), 403 (customer vs admin), profile ownership, 404 |
| product-service | `ProductServiceTest`, `ProductServiceCrudTest` (unit) | CRUD logic, not-found paths, client cannot set id |
| product-service | `ProductApiIntegrationTest` (integration) | CRUD over HTTP with JWT, admin-only writes (403), validation 400 + field errors, 404, search/filter, malformed JSON |
| inventory-service | `InventoryServiceTest` | reserve / confirm / release lifecycle, insufficient stock, exact-stock, negative/zero quantity, unknown product, upsert rules |
| order-service | `OrderServiceTest`, `OrderServiceExtraTest` | checkout success + total, rollback of reservations when a later item fails, inventory down, cart kept on failure, status update, not-found |
| order-service | `CartServiceTest` | create-on-demand cart, add new / existing line, remove, clear, product-service failure |
| order-service | `FeignAuthInterceptorTest` | inventory calls re-signed with a `ROLE_SERVICE` token, product calls keep the user token |
| order-service | `OrderControllerSecurityTest` | owner 200 / other customer 403 / admin 200 (no IDOR) |
| api-gateway | `JwtAuthGlobalFilterTest` | edge validation: missing / expired / forged / wrong-issuer / no-role tokens -> 401; auth + UI + CORS preflight pass; internal inventory endpoints -> 403 |

## 7. Where each task lives

| Task | Where |
|---|---|
| Design microservices for user/product/order/inventory | 4 separate Maven modules, each with its own DB |
| JWT-based authentication | `common-security` (`JwtUtil`, `JwtAuthFilter`) + `user-service/AuthController` |
| CRUD APIs for product management | `product-service/ProductController` |
| Cart and order placement workflow | `order-service/CartService`, `order-service/OrderService` |
| Inventory updates during order processing | `inventory-service/InventoryService` (`reserveStock`/`confirmDeduction`/`releaseStock`), invoked from `OrderService.placeOrder()` |
| API Gateway for routing requests | `api-gateway/application.yml` routes |
| Service discovery using Eureka | `eureka-server` + `@EnableDiscoveryClient` on every service |
| Load balancing for services | `order-service`'s `ProductClient` / `InventoryClient` `@FeignClient`s, resolved via Eureka + Spring Cloud LoadBalancer |
| Unit and integration test cases | `src/test/java` in each module |
| Deploy and validate end-to-end | Section 5 above |

## 8. Security model (Rubric: JWT Authentication and Security)

| Layer | Control |
|---|---|
| Passwords | BCrypt hashed; login errors never reveal whether a username exists |
| Token | HS256, issuer `freshcart-user-service`, 24 h expiry, claims `sub`, `role`, `userId`; secret must be >= 32 bytes (checked at startup) and is served centrally by the Config Server |
| Gateway | verifies the token **before routing**; `/api/auth/**` is the only public API; `/api/inventory/{reserve,confirm,release}` are never reachable from outside |
| Services | each service re-validates the token (defence in depth), stateless sessions, CSRF disabled (no cookies) |
| Roles | `ADMIN`: product/stock writes, order status, list users. `CUSTOMER`: browse, cart, own orders/profile. `SERVICE`: internal stock mutations only |
| Admin accounts | creating an `ADMIN` needs the `adminCode` (`ADMIN_SIGNUP_CODE`, default `FRESHCART-ADMIN-2026`) — otherwise anyone could self-register as admin |
| Object-level access | customers can read only their own orders and profile |
| Service-to-service | order-service signs calls to inventory-service with a 60-second `ROLE_SERVICE` token, so customers cannot call reserve/release themselves |
| Errors | 401 (missing / invalid / expired token, with the reason), 403 (role not allowed), always JSON |

## 9. Error handling (Rubric: Microservices — robust error handling)

Every service returns the same JSON shape: `{ "timestamp", "status", "reason", "error", "path", ["fieldErrors"] }`.

| Situation | Status |
|---|---|
| Bean-validation failure (with per-field messages), malformed JSON, bad parameter | 400 |
| Missing / invalid / expired token | 401 |
| Wrong role, other user's data, internal endpoint | 403 |
| Unknown product / order / stock record / endpoint | 404 |
| Insufficient stock, order could not be placed, duplicate data | 409 |
| Downstream service failed or Eureka has no instance (gateway circuit breaker / Feign handler) | 503 |
| Any unexpected exception (logged server-side, no stack trace to the client) | 500 |

Resilience: Eureka health checks + short lease times, Feign timeouts (5 s), gateway circuit breaker (15 s time limit) with fallback response, GET retries, reservation rollback on failed checkout, DB row locking against overselling.

## 10. Notes / things to call out in your submission

- Credentials and the JWT secret come from environment variables / the Config Server — never hard-code them in production.
- `ddl-auto: update` is convenient for coursework; production would use Flyway/Liquibase migrations.
- The Config Server serves files from its classpath (`native` profile); production would point it at a Git repository.
- One PostgreSQL instance hosts four databases for convenience; a real deployment would use one instance per service.

## 11. Web UI

A simple browser front end is served by the api-gateway. Start Eureka, the four services and
the gateway as usual, then open **http://localhost:8080/index.html**.

- Sign in / create an account (choose *Admin* to add products and stock — it asks for the admin registration code, default `FRESHCART-ADMIN-2026`).
- Shop: browse products with live stock, add to cart.
- Cart: place an order with a delivery address.
- Orders: see your orders and their status.
- Manage (admin only): add products, set stock, update order status, view inventory.

The page lives in `api-gateway/src/main/resources/static/index.html`; restart the gateway after changing it.
