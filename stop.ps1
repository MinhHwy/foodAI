param(
    [string]$ProjectName = "foodai",
    [string]$EnvFile = ".env"
)
$ErrorActionPreference = "Continue"
Set-Location $PSScriptRoot
$envPath = if ([System.IO.Path]::IsPathRooted($EnvFile)) { $EnvFile } else { Join-Path $PSScriptRoot $EnvFile }
$envArg = if (Test-Path -LiteralPath $envPath) { @("--env-file", $envPath) } else { @() }
Write-Host "Đang dừng các container FoodAI (project=$ProjectName, bảo toàn toàn bộ dữ liệu MySQL & ảnh tải lên)..." -ForegroundColor Cyan
docker compose -p $ProjectName @envArg stop
if ($LASTEXITCODE -ne 0) { throw "Không thể dừng dịch vụ FoodAI." }
Write-Host "[OK] Đã dừng FoodAI an toàn. Dữ liệu vẫn được giữ nguyên trong Docker volumes." -ForegroundColor Green