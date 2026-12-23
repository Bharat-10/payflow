# End-to-end walkthrough of PayFlow. Run after start-services.ps1 and wait until all 5 windows show "Started".
$ErrorActionPreference = "Stop"
$M = "http://localhost:8081"; $P = "http://localhost:8082"; $L = "http://localhost:8083"
$W = "http://localhost:8084"; $B = "http://localhost:8085"

function Step($title) { Write-Host "`n=== $title" -ForegroundColor Cyan }
function Show($obj) { $obj | ConvertTo-Json -Depth 6 | Write-Host }

Step "1. Merchant signs up (the API key is shown only once)"
$email = "store" + (Get-Random) + "@payflow.dev"
$signup = Invoke-RestMethod -Method Post -Uri "$M/v1/merchants/signup" -ContentType "application/json" `
    -Body (@{ name = "Demo Store"; email = $email } | ConvertTo-Json)
Show $signup
$auth = @{ Authorization = "Bearer $($signup.apiKey)" }

Step "2. Merchant sets a webhook URL (the bank-simulator pretends to be the merchant's server)"
Show (Invoke-RestMethod -Method Put -Uri "$M/v1/merchants/me/webhook" -Headers $auth -ContentType "application/json" `
    -Body (@{ url = "$B/test-merchant/webhook" } | ConvertTo-Json))
Invoke-RestMethod -Method Post -Uri "$B/test-merchant/stats/reset" | Out-Null

Step "3. Create a Rs 500.00 payment with an Idempotency-Key"
$key = [guid]::NewGuid().ToString()
$body = @{ amount = 50000; currency = "INR"; orderReference = "order-1001"; capture = $false
           card = @{ number = "4111 1111 1111 1111"; expMonth = 12; expYear = 2030; cvv = "123" } } | ConvertTo-Json
$first = Invoke-WebRequest -UseBasicParsing -Method Post -Uri "$P/v1/payments" -ContentType "application/json" `
    -Headers ($auth + @{ "Idempotency-Key" = $key }) -Body $body
$payment = $first.Content | ConvertFrom-Json
Write-Host "HTTP $($first.StatusCode)"; Show $payment

Step "4. Network glitch! The client retries with the SAME key -> same payment, no second charge"
$retry = Invoke-WebRequest -UseBasicParsing -Method Post -Uri "$P/v1/payments" -ContentType "application/json" `
    -Headers ($auth + @{ "Idempotency-Key" = $key }) -Body $body
$replayed = $retry.Content | ConvertFrom-Json
Write-Host "HTTP $($retry.StatusCode), Idempotent-Replayed: $($retry.Headers['Idempotent-Replayed'])"
Write-Host "Same payment id? $($replayed.id -eq $payment.id)" -ForegroundColor Green

Step "5. Capture the payment"
Show (Invoke-RestMethod -Method Post -Uri "$P/v1/payments/$($payment.id)/capture" -Headers $auth)

Step "6. Refund Rs 200.00 (runs as a SAGA in the background: ledger hold -> bank refund -> ledger commit)"
$refund = Invoke-RestMethod -Method Post -Uri "$P/v1/payments/$($payment.id)/refunds" -Headers $auth `
    -ContentType "application/json" -Body (@{ amount = 20000; reason = "customer returned item" } | ConvertTo-Json)
Show $refund
Start-Sleep -Seconds 3
Write-Host "After 3 seconds:"
Show (Invoke-RestMethod -Uri "$P/v1/refunds/$($refund.id)" -Headers $auth)
Show (Invoke-RestMethod -Uri "$P/v1/payments/$($payment.id)" -Headers $auth)

Step "7. Try to refund more than is left (Rs 400 > Rs 300 remaining) -> refused"
try {
    Invoke-RestMethod -Method Post -Uri "$P/v1/payments/$($payment.id)/refunds" -Headers $auth `
        -ContentType "application/json" -Body (@{ amount = 40000 } | ConvertTo-Json) | Out-Null
} catch { Write-Host "Refused as expected: HTTP $([int]$_.Exception.Response.StatusCode) $($_.ErrorDetails.Message)" -ForegroundColor Green }

Step "8. A declined card"
$declined = @{ amount = 1000; currency = "INR"; capture = $true
               card = @{ number = "4000 0000 0000 0002"; expMonth = 12; expYear = 2030; cvv = "123" } } | ConvertTo-Json
Show (Invoke-RestMethod -Method Post -Uri "$P/v1/payments" -Headers $auth -ContentType "application/json" -Body $declined)

Step "9. Ledger: merchant balance and the double-entry consistency check"
Show (Invoke-RestMethod -Uri "$L/ledger/merchants/$($signup.merchantId)/balance")
Show (Invoke-RestMethod -Uri "$L/ledger/verify")

Step "10. Webhooks (the fake merchant rejects ~30% on purpose; watch the retries succeed)"
Write-Host "Waiting 20 seconds for retries..."
Start-Sleep -Seconds 20
Show (Invoke-RestMethod -Uri "$B/test-merchant/stats")
$deliveries = Invoke-RestMethod -Uri "$W/v1/webhook-deliveries" -Headers $auth
# ForEach-Object unwraps the JSON array (Windows PowerShell 5.1 passes it down the pipe as one object)
$deliveries | ForEach-Object { $_ } | Select-Object eventType, status, attempts, lastStatusCode | Format-Table -AutoSize

Write-Host "`nDone. API key for manual testing: $($signup.apiKey)" -ForegroundColor Yellow
