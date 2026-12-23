# Starts the infra (Docker), the 5 services and the dashboard, each in its own window.
# First run: build the backend once (cd backend; .\mvnw.cmd -DskipTests package) and npm install in frontend.
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
docker compose up -d
$services = @("merchant-service", "bank-simulator", "ledger-service", "webhook-service", "payment-service")
foreach ($s in $services) {
    $cmd = "`$host.UI.RawUI.WindowTitle = '$s'; Set-Location '$root\backend'; .\mvnw.cmd -q -pl $s spring-boot:run"
    Start-Process powershell -ArgumentList "-NoExit", "-Command", $cmd
    Start-Sleep -Seconds 4
}
$ui = "`$host.UI.RawUI.WindowTitle = 'dashboard'; Set-Location '$root\frontend'; npm run dev"
Start-Process powershell -ArgumentList "-NoExit", "-Command", $ui
Write-Host "Started. Wait ~30 seconds, then open http://localhost:5173 (or run .\scripts\demo.ps1)"
