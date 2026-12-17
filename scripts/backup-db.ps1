param(
    [string]$ProjectName = "foodai",
    [string]$EnvFile = ".env",
    [string]$OutputDir = "backups"
)
$ErrorActionPreference = "Stop"
$repoRoot = Split-Path $PSScriptRoot -Parent
Set-Location $repoRoot

$envPath = if ([System.IO.Path]::IsPathRooted($EnvFile)) { $EnvFile } else { Join-Path $repoRoot $EnvFile }
if (-not (Test-Path $envPath)) {
    throw "Chưa tìm thấy tệp $EnvFile."
}
$outFolder = if ([System.IO.Path]::IsPathRooted($OutputDir)) { $OutputDir } else { Join-Path $repoRoot $OutputDir }
New-Item -ItemType Directory -Force -Path $outFolder | Out-Null

$stamp = Get-Date -Format "yyyyMMdd_HHmmss"
$outFile = Join-Path $outFolder "foodai_backup_$stamp.sql"

Write-Host "Đang xuất bản sao lưu MySQL từ container (project=$ProjectName)..." -ForegroundColor Cyan
$prevEap = $ErrorActionPreference; $ErrorActionPreference = "Continue"
docker compose -p $ProjectName --env-file $envPath exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump --no-defaults -u root --single-transaction --routines --triggers --default-character-set=utf8mb4 "$MYSQL_DATABASE"' | Out-File -FilePath $outFile -Encoding utf8
$dumpCode = $LASTEXITCODE; $ErrorActionPreference = $prevEap

if ($dumpCode -ne 0) {
    throw "Sao lưu cơ sở dữ liệu thất bại."
}
$sha = (Get-FileHash -Algorithm SHA256 $outFile).Hash
Write-Host "[OK] Đã lưu bản sao lưu tại: $outFile" -ForegroundColor Green
Write-Host "     SHA-256: $sha"
