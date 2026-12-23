# Runs every PayFlow benchmark and writes load-tests\results\summary.md
# Needs: docker compose up -d, all 5 services running (scripts\start-services.ps1), and k6 installed.
# Takes about 3-4 minutes.
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
New-Item -ItemType Directory -Force -Path results | Out-Null

# NOTE: PowerShell variables are case-insensitive, so never name a variable $m next to $M
$M = "http://localhost:8081"; $P = "http://localhost:8082"; $L = "http://localhost:8083"; $B = "http://localhost:8085"

function Post($url, $body, $headers = @{}) {
    Invoke-RestMethod -Method Post -Uri $url -Headers $headers -ContentType "application/json" -Body ($body | ConvertTo-Json -Depth 5)
}
function NewMerchant($name) {
    Post "$M/v1/merchants/signup" @{ name = $name; email = ("bench" + (Get-Random) + "@payflow.dev") }
}
function Step($t) { Write-Host "`n=== $t" -ForegroundColor Cyan }

# ------------------------------------------------------------------ 1. idempotency race
Step "1/5 Idempotency race: 50 identical requests at the same moment"
$merchant = NewMerchant "Race Store"
$run = [guid]::NewGuid().ToString().Substring(0, 8)
k6 run --quiet -e API_KEY=$($merchant.apiKey) -e RUN_ID=$run idempotency-race.js
$race = Get-Content results\race.json | ConvertFrom-Json
$dbCount = [int](docker exec -e MYSQL_PWD=root payflow-mysql-1 mysql -uroot -N -e "SELECT COUNT(*) FROM payment_db.payments WHERE order_reference='race-$run';")
Write-Host "Payments in the database: $dbCount (expected 1)" -ForegroundColor Green

# ------------------------------------------------------------------ 2. throughput
Step "2/5 Throughput: 50 users creating + capturing payments for 30 s"
k6 run --quiet throughput.js
$tp = Get-Content results\throughput.json | ConvertFrom-Json

# ------------------------------------------------------------------ 3. rate limiting
Step "3/5 Rate limiting: 300 requests from one merchant in a burst"
k6 run --quiet rate-limit.js
$rl = Get-Content results\rate-limit.json | ConvertFrom-Json

# ------------------------------------------------------------------ 4. refund saga + webhooks under failure
Step "4/5 Reliability: 100 payments + 100 refunds, merchant server rejecting ~30% of webhooks"
$merchant = NewMerchant "Reliability Store"
$auth = @{ Authorization = "Bearer $($merchant.apiKey)" }
Invoke-RestMethod -Method Put -Uri "$M/v1/merchants/me/webhook" -Headers $auth -ContentType "application/json" `
    -Body (@{ url = "$B/test-merchant/webhook" } | ConvertTo-Json) | Out-Null
Invoke-RestMethod -Method Post -Uri "$B/test-merchant/stats/reset" | Out-Null

$N = 100
$refundIds = @()
$start = Get-Date
for ($i = 1; $i -le $N; $i++) {
    $pay = Post "$P/v1/payments" @{ amount = 10000; currency = "INR"; orderReference = "rel-$i"; capture = $true
        card = @{ number = "4111111111111111"; expMonth = 12; expYear = 2030; cvv = "123" } } ($auth + @{ "Idempotency-Key" = [guid]::NewGuid().ToString() })
    $ref = Post "$P/v1/payments/$($pay.id)/refunds" @{ amount = 5000; reason = "benchmark" } $auth
    $refundIds += $ref.id
}
Write-Host "Created $N payments and $N refunds. Waiting for sagas and webhooks to finish..."
$expectedWebhooks = $N * 3   # payment.authorized + payment.captured + refund.succeeded
$deadline = (Get-Date).AddMinutes(4)
do {
    Start-Sleep -Seconds 5
    $succeeded = 0
    foreach ($id in $refundIds) {
        if ((Invoke-RestMethod -Uri "$P/v1/refunds/$id" -Headers $auth).status -eq "SUCCEEDED") { $succeeded++ }
    }
    $wh = Invoke-RestMethod -Uri "$B/test-merchant/stats"
    Write-Host ("  refunds succeeded: {0}/{1}   webhooks delivered: {2}/{3}" -f $succeeded, $N, $wh.uniqueEventsAccepted, $expectedWebhooks)
} while (($succeeded -lt $N -or $wh.uniqueEventsAccepted -lt $expectedWebhooks) -and (Get-Date) -lt $deadline)
$settleSeconds = [math]::Round(((Get-Date) - $start).TotalSeconds)

# ------------------------------------------------------------------ 5. ledger
Step "5/5 Ledger consistency after everything above"
$ledger = Invoke-RestMethod -Uri "$L/ledger/verify"
$ledger | ConvertTo-Json | Write-Host

# ------------------------------------------------------------------ summary
$summary = @"
# PayFlow benchmark results ($(Get-Date -Format "yyyy-MM-dd"))
Laptop run: all 5 services + MySQL, Redis and Kafka on one machine; bank-simulator adds 50 ms latency per bank call.

| Test | Result |
|---|---|
| Idempotency race | 50 identical concurrent requests -> **$dbCount payment** in the database ($($race.created) created, $($race.replayed) replayed, $($race.inProgress409) told to retry, $($race.other) other) |
| Throughput (authorize + capture) | **$($tp.requestsPerSecond) payments/s**, p50 $($tp.p50ms) ms, **p95 $($tp.p95ms) ms**, p99 $($tp.p99ms) ms, success $($tp.successRate)% ($($tp.totalPayments) payments) |
| Rate limiting | 300-request burst from one merchant: $($rl.allowed) allowed, **$($rl.limited429) rejected with 429**, $($rl.errors5xx) server errors, in $($rl.durationSeconds) s |
| Refund saga | **$succeeded/$N refunds** reached SUCCEEDED (ledger hold -> bank -> ledger commit) |
| Webhooks under failure | **$($wh.uniqueEventsAccepted)/$expectedWebhooks events delivered** while the merchant rejected $($wh.rejectedOnPurpose) of $($wh.deliveryAttemptsReceived) attempts ($([math]::Round(100 * $wh.rejectedOnPurpose / [math]::Max(1, $wh.deliveryAttemptsReceived)))%); all settled in $settleSeconds s |
| Ledger | consistent = **$($ledger.consistent)**, sum of all balances = $($ledger.sumOfAllBalances), unbalanced entries = $($ledger.unbalancedEntries) |
"@
$summary | Out-File -Encoding utf8 results\summary.md
Write-Host "`n$summary" -ForegroundColor Yellow
Write-Host "`nSaved to load-tests\results\summary.md"
