# Starts all 5 services, each in its own PowerShell window.
# Before running: docker compose up -d   (and stop url-shortener / streamly containers first)
# First time only, build once so the windows don't all download dependencies at the same time:
#   .\mvnw.cmd -q -DskipTests package
$root = Split-Path -Parent $PSScriptRoot
$services = @("merchant-service", "bank-simulator", "ledger-service", "webhook-service", "payment-service")
foreach ($s in $services) {
    $cmd = "`$host.UI.RawUI.WindowTitle = '$s'; Set-Location '$root'; .\mvnw.cmd -q -pl $s spring-boot:run"
    Start-Process powershell -ArgumentList "-NoExit", "-Command", $cmd
    Start-Sleep -Seconds 4
}
Write-Host "Started. Wait ~30 seconds, then run: .\scripts\demo.ps1"
