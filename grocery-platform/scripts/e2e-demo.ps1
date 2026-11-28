# End-to-end demo for Windows PowerShell.  Start all services first, then:  .\scripts\e2e-demo.ps1
$GW = if ($env:GW) { $env:GW } else { "http://localhost:8080" }
$AdminCode = if ($env:ADMIN_CODE) { $env:ADMIN_CODE } else { "FRESHCART-ADMIN-2026" }
$suf = Get-Random -Maximum 99999
$script:pass = 0; $script:fail = 0

function Call($method, $path, $token, $body) {
  $headers = @{}
  if ($token) { $headers["Authorization"] = "Bearer $token" }
  try {
    $params = @{ Method = $method; Uri = "$GW$path"; Headers = $headers; ContentType = "application/json"; UseBasicParsing = $true }
    if ($body) { $params["Body"] = $body }
    $r = Invoke-WebRequest @params
    return @{ Code = [int]$r.StatusCode; Json = ($r.Content | ConvertFrom-Json -ErrorAction SilentlyContinue) }
  } catch {
    $code = 0; if ($_.Exception.Response) { $code = [int]$_.Exception.Response.StatusCode }
    return @{ Code = $code; Json = $null }
  }
}
function Check($desc, $expected, $actual) {
  if ($expected -eq $actual) { Write-Host "  PASS  $desc (HTTP $actual)" -ForegroundColor Green; $script:pass++ }
  else { Write-Host "  FAIL  $desc (expected $expected, got $actual)" -ForegroundColor Red; $script:fail++ }
}

Write-Host "== 1. Authentication =="
$r = Call POST /api/auth/register $null ('{"username":"admin' + $suf + '","email":"admin' + $suf + '@fc.com","password":"admin123","role":"ADMIN"}')
Check "Admin registration WITHOUT code is refused" 403 $r.Code
$r = Call POST /api/auth/register $null ('{"username":"admin' + $suf + '","email":"admin' + $suf + '@fc.com","password":"admin123","role":"ADMIN","adminCode":"' + $AdminCode + '"}')
Check "Admin registration with code" 201 $r.Code
$r = Call POST /api/auth/register $null ('{"username":"cust' + $suf + '","email":"cust' + $suf + '@fc.com","password":"secret123","fullName":"Jaya"}')
Check "Customer registration" 201 $r.Code
$r = Call POST /api/auth/login $null ('{"username":"cust' + $suf + '","password":"wrong"}')
Check "Wrong password" 401 $r.Code
$r = Call POST /api/auth/login $null ('{"username":"admin' + $suf + '","password":"admin123"}')
Check "Admin login" 200 $r.Code; $admin = $r.Json.token
$r = Call POST /api/auth/login $null ('{"username":"cust' + $suf + '","password":"secret123"}')
Check "Customer login" 200 $r.Code; $cust = $r.Json.token

Write-Host "== 2. Security =="
$r = Call GET /api/products $null $null;               Check "No token -> 401" 401 $r.Code
$r = Call GET /api/products "bad.token.here" $null;    Check "Garbage token -> 401" 401 $r.Code
$r = Call POST /api/products $cust '{"name":"Hack","price":1}'; Check "Customer cannot create product -> 403" 403 $r.Code
$r = Call POST /api/inventory/reserve $cust '{"productId":1,"quantity":1}'; Check "Internal endpoint blocked at gateway -> 403" 403 $r.Code

Write-Host "== 3. Products =="
$r = Call POST /api/products $admin '{"name":"","price":-1}'; Check "Invalid product -> 400" 400 $r.Code
$r = Call POST /api/products $admin ('{"name":"Organic Bananas ' + $suf + '","category":"produce","price":2.50,"unit":"dozen","perishable":true}')
Check "Admin creates product" 201 $r.Code; $pid = $r.Json.id
$r = Call GET "/api/products/$pid" $cust $null; Check "Customer reads product" 200 $r.Code
$r = Call GET /api/products/99999999 $cust $null; Check "Unknown product -> 404" 404 $r.Code

Write-Host "== 4. Inventory, cart, order =="
$r = Call POST /api/inventory/stock $admin ('{"productId":' + $pid + ',"quantity":10,"storeLocation":"Dark Store - Tirupati"}'); Check "Admin stocks 10 units" 200 $r.Code
$r = Call POST /api/cart/items $cust ('{"productId":' + $pid + ',"quantity":3}'); Check "Add 3 to cart" 200 $r.Code
$r = Call POST /api/orders $cust '{"deliveryAddress":"12 Riverside Rd"}'; Check "Checkout succeeds" 201 $r.Code; $oid = $r.Json.id
$r = Call GET "/api/inventory/product/$pid" $cust $null; Check "Stock read" 200 $r.Code; Write-Host "        -> $($r.Json.quantityAvailable) units available (expect 7)"
$r = Call POST /api/cart/items $cust ('{"productId":' + $pid + ',"quantity":8}')
$r = Call POST /api/orders $cust '{"deliveryAddress":"12 Riverside Rd"}'; Check "Order above stock -> 409" 409 $r.Code

Write-Host "== 5. Object-level authorisation =="
Call POST /api/auth/register $null ('{"username":"other' + $suf + '","email":"other' + $suf + '@fc.com","password":"secret123"}') | Out-Null
$r = Call POST /api/auth/login $null ('{"username":"other' + $suf + '","password":"secret123"}'); $other = $r.Json.token
$r = Call GET "/api/orders/$oid" $other $null; Check "Other customer cannot read my order -> 403" 403 $r.Code
$r = Call GET "/api/orders/$oid" $cust $null;  Check "Owner reads own order" 200 $r.Code
$r = Call PUT "/api/orders/$oid/status?status=OUT_FOR_DELIVERY" $cust $null; Check "Customer cannot change status -> 403" 403 $r.Code
$r = Call PUT "/api/orders/$oid/status?status=OUT_FOR_DELIVERY" $admin $null; Check "Admin updates status" 200 $r.Code

Write-Host ""; Write-Host "RESULT: $($script:pass) passed, $($script:fail) failed"
