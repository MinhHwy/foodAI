param(
    [string]$ProjectName = "foodai",
    [string]$EnvFile = ".env"
)
$ErrorActionPreference = "Continue"
Set-Location $PSScriptRoot
$envPath = if ([System.IO.Path]::IsPathRooted($EnvFile)) { $EnvFile } else { Join-Path $PSScriptRoot $EnvFile }
$httpPort = 8088
if ((Test-Path -LiteralPath $envPath) -and ([System.IO.File]::ReadAllText($envPath) -match "(?m)^FOODAI_HTTP_PORT=(\d+)")) {
    $httpPort = [int]$Matches[1]
}
$envArg = if (Test-Path -LiteralPath $envPath) { @("--env-file", $envPath) } else { @() }
docker compose -p $ProjectName @envArg ps
try {
    $health = Invoke-RestMethod -Uri "http://localhost:$httpPort/api/health" -TimeoutSec 5
    Write-Host "[OK] HTTP Health Check (http://localhost:$httpPort/api/health): $($health | ConvertTo-Json -Compress)" -ForegroundColor Green
} catch {
    Write-Host "[WARN] Chưa kết nối được http://localhost:$httpPort/api/health ($($_.Exception.Message))" -ForegroundColor Yellow
}