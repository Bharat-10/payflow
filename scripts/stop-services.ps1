# Stops the services and the dashboard by port. Containers keep running (docker compose stop).
foreach ($port in 8081, 8082, 8083, 8084, 8085, 5173) {
    $conn = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($conn) {
        Stop-Process -Id $conn.OwningProcess -Force
        Write-Host "Stopped the process on port $port"
    }
}
Write-Host "Done. You can close the service windows."
