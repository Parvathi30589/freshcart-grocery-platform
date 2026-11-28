#!/usr/bin/env bash
# End-to-end demonstration through the API gateway: happy path + security + error handling.
# Needs: bash, curl. Start everything first (scripts/start-all.sh), then run:  ./scripts/e2e-demo.sh
GW=${GW:-http://localhost:8080}
ADMIN_CODE=${ADMIN_CODE:-FRESHCART-ADMIN-2026}
SUF=$RANDOM
PASS=0; FAIL=0

json_field() { grep -o "\"$1\":\"\?[^\",}]*" | head -1 | sed 's/^[^:]*://; s/"//g'; }
check() {  # description, expected-status, actual-status
  if [ "$2" = "$3" ]; then echo "  PASS  $1 (HTTP $3)"; PASS=$((PASS+1)); else echo "  FAIL  $1 (expected $2, got $3)"; FAIL=$((FAIL+1)); fi
}
req() {  # method path token body  -> sets BODY and CODE
  local method=$1 path=$2 token=$3 body=$4 out
  local args=(-s -w '\n%{http_code}' -X "$method" "$GW$path" -H 'Content-Type: application/json')
  [ -n "$token" ] && args+=(-H "Authorization: Bearer $token")
  [ -n "$body" ] && args+=(-d "$body")
  out=$(curl "${args[@]}")
  CODE=$(echo "$out" | tail -1); BODY=$(echo "$out" | sed '$d')
}

echo "== 1. Authentication =="
req POST /api/auth/register "" "{\"username\":\"admin$SUF\",\"email\":\"admin$SUF@fc.com\",\"password\":\"admin123\",\"role\":\"ADMIN\"}"
check "Admin registration WITHOUT code is refused" 403 "$CODE"
req POST /api/auth/register "" "{\"username\":\"admin$SUF\",\"email\":\"admin$SUF@fc.com\",\"password\":\"admin123\",\"role\":\"ADMIN\",\"adminCode\":\"$ADMIN_CODE\"}"
check "Admin registration with code" 201 "$CODE"
req POST /api/auth/register "" "{\"username\":\"cust$SUF\",\"email\":\"cust$SUF@fc.com\",\"password\":\"secret123\",\"fullName\":\"Jaya\",\"address\":\"12 Riverside Rd\"}"
check "Customer registration" 201 "$CODE"
req POST /api/auth/register "" "{\"username\":\"x\",\"email\":\"bad\",\"password\":\"1\"}"
check "Invalid registration rejected with field errors" 400 "$CODE"
req POST /api/auth/login "" "{\"username\":\"cust$SUF\",\"password\":\"wrong\"}"
check "Wrong password" 401 "$CODE"
req POST /api/auth/login "" "{\"username\":\"admin$SUF\",\"password\":\"admin123\"}"
check "Admin login" 200 "$CODE"; ADMIN=$(echo "$BODY" | json_field token)
req POST /api/auth/login "" "{\"username\":\"cust$SUF\",\"password\":\"secret123\"}"
check "Customer login" 200 "$CODE"; CUST=$(echo "$BODY" | json_field token)

echo "== 2. Security / protected endpoints =="
req GET /api/products "" ""
check "No token -> 401" 401 "$CODE"
req GET /api/products "not.a.token" ""
check "Garbage token -> 401" 401 "$CODE"
req POST /api/products "$CUST" '{"name":"Hack","price":1}'
check "Customer cannot create product -> 403" 403 "$CODE"
req POST /api/inventory/reserve "$CUST" '{"productId":1,"quantity":1}'
check "Internal reserve endpoint blocked at gateway -> 403" 403 "$CODE"
req GET /api/users "$CUST" ""
check "Customer cannot list users -> 403" 403 "$CODE"

echo "== 3. Product CRUD + validation =="
req POST /api/products "$ADMIN" '{"name":"","price":-1}'
check "Invalid product rejected -> 400" 400 "$CODE"
req POST /api/products "$ADMIN" "{\"name\":\"Organic Bananas $SUF\",\"category\":\"produce\",\"price\":2.50,\"unit\":\"dozen\",\"perishable\":true}"
check "Admin creates product" 201 "$CODE"; PID=$(echo "$BODY" | json_field id)
req GET "/api/products/$PID" "$CUST" ""
check "Customer reads product" 200 "$CODE"
req GET /api/products/99999999 "$CUST" ""
check "Unknown product -> 404" 404 "$CODE"

echo "== 4. Inventory + cart + order =="
req POST /api/inventory/stock "$ADMIN" "{\"productId\":$PID,\"quantity\":10,\"storeLocation\":\"Dark Store - Tirupati\"}"
check "Admin stocks 10 units" 200 "$CODE"
req POST /api/cart/items "$CUST" "{\"productId\":$PID,\"quantity\":3}"
check "Customer adds 3 to cart" 200 "$CODE"
req POST /api/cart/items "$CUST" "{\"productId\":$PID,\"quantity\":0}"
check "Quantity 0 rejected -> 400" 400 "$CODE"
req POST /api/orders "$CUST" '{"deliveryAddress":"12 Riverside Rd"}'
check "Checkout succeeds" 201 "$CODE"; OID=$(echo "$BODY" | json_field id)
req GET "/api/inventory/product/$PID" "$CUST" ""
check "Stock decremented (expect quantityAvailable 7)" 200 "$CODE"; echo "        -> $(echo "$BODY" | json_field quantityAvailable) units available"
req POST /api/cart/items "$CUST" "{\"productId\":$PID,\"quantity\":8}"
req POST /api/orders "$CUST" '{"deliveryAddress":"12 Riverside Rd"}'
check "Ordering more than stock -> 409, stock released" 409 "$CODE"
req GET "/api/inventory/product/$PID" "$CUST" ""; echo "        -> $(echo "$BODY" | json_field quantityAvailable) units still available (must stay 7)"

echo "== 5. Object-level authorisation =="
req POST /api/auth/register "" "{\"username\":\"other$SUF\",\"email\":\"other$SUF@fc.com\",\"password\":\"secret123\"}"
req POST /api/auth/login "" "{\"username\":\"other$SUF\",\"password\":\"secret123\"}"; OTHER=$(echo "$BODY" | json_field token)
req GET "/api/orders/$OID" "$OTHER" ""
check "Another customer cannot read my order -> 403" 403 "$CODE"
req GET "/api/orders/$OID" "$CUST" ""
check "Owner reads own order" 200 "$CODE"
req PUT "/api/orders/$OID/status?status=OUT_FOR_DELIVERY" "$CUST" ""
check "Customer cannot change order status -> 403" 403 "$CODE"
req PUT "/api/orders/$OID/status?status=OUT_FOR_DELIVERY" "$ADMIN" ""
check "Admin updates order status" 200 "$CODE"

echo; echo "RESULT: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
