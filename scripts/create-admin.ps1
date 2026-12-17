param(
    [string]$Email = "admin@foodai.local",
    [string]$FullName = "FoodAI Administrator",
    [string]$ProjectName = "foodai",
    [string]$EnvFile = ".env",
    [SecureString]$Password = $null
)
$ErrorActionPreference = "Stop"
$repoRoot = Split-Path $PSScriptRoot -Parent
Set-Location $repoRoot

$envPath = if ([System.IO.Path]::IsPathRooted($EnvFile)) { $EnvFile } else { Join-Path $repoRoot $EnvFile }
if (-not (Test-Path $envPath)) {
    throw "Chưa tìm thấy tệp $EnvFile. Hãy chạy .\start.ps1 trước."
}
$envText = [System.IO.File]::ReadAllText($envPath)
$httpPort = 8088
if ($envText -match "(?m)^FOODAI_HTTP_PORT=(\d+)") { $httpPort = [int]$Matches[1] }

$normEmail = $Email.Trim().ToLowerInvariant()
if ($normEmail -notmatch "^[^@\s]+@[^@\s]+\.[^@\s]+$") {
    throw "Địa chỉ email không hợp lệ: $Email"
}

# Check if already exists inside containerized MySQL (using container's own MYSQL_ROOT_PASSWORD env var; zero password on host CLI)
$checkSql = "SELECT CONCAT(id, ':', role) FROM users WHERE LOWER(email) = '$($normEmail.Replace("'", "''"))' LIMIT 1;"
$prevEap = $ErrorActionPreference; $ErrorActionPreference = "Continue"

$existing = ($checkSql | docker compose -p $ProjectName --env-file $envPath exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --no-defaults -u root -D "$MYSQL_DATABASE" -N -s' 2>$null)

$checkCode = $LASTEXITCODE; $ErrorActionPreference = $prevEap
if ($LASTEXITCODE -ne 0) {
    throw "Không thể truy vấn container MySQL. Hãy đảm bảo hệ thống đang chạy (.\status.ps1)."
}
$existingTrim = ($existing | Out-String).Trim()
if ($existingTrim -match "^(\d+):ADMIN$") {
    Write-Host "[OK] Tài khoản '$normEmail' (ID=$($Matches[1])) đã có quyền ADMIN (idempotent, không tạo trùng)." -ForegroundColor Green
    exit 0
}

if (-not $existingTrim) {
    $secPwd = if ($null -ne $Password) { $Password } else { Read-Host "Nhập mật khẩu cho tài khoản Admin mới ($normEmail, tối thiểu 8 ký tự)" -AsSecureString }
    $bstr = [System.Runtime.InteropServices.Marshal]::SecureStringToBSTR($secPwd)
    try {
        $plainPwd = [System.Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr)
    } finally {
        [System.Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
    }
    if (-not $plainPwd -or $plainPwd.Length -lt 8) {
        throw "Mật khẩu Admin phải có ít nhất 8 ký tự."
    }
    $regBody = @{ fullName = $FullName; email = $normEmail; password = $plainPwd } | ConvertTo-Json -Compress
    $plainPwd = $null
    $null = Invoke-RestMethod -Method Post -Uri "http://localhost:$httpPort/api/v1/auth/register" -ContentType "application/json; charset=utf-8" -Body ([System.Text.Encoding]::UTF8.GetBytes($regBody))
    $regBody = $null
    Write-Host "[OK] Đã khởi tạo tài khoản '$normEmail' qua quy trình băm mật khẩu BCrypt chuẩn của Backend." -ForegroundColor Cyan
}

$promoteSql = @"
SET NAMES utf8mb4;
START TRANSACTION;
SET @uid := (SELECT id FROM users WHERE LOWER(email) = '$($normEmail.Replace("'", "''"))' FOR UPDATE);
SELECT IF(@uid IS NOT NULL, 'admin_user_found ok', (SELECT 1 UNION ALL SELECT 2)) AS user_guard;
UPDATE users SET role = 'ADMIN', account_status = 'ACTIVE', token_version = COALESCE(token_version, 0) + 1 WHERE id = @uid;
INSERT INTO audit_logs (actor_user_id, actor_email, action_code, object_type, object_id, outcome, details_json, created_at)
VALUES (@uid, '$($normEmail.Replace("'", "''"))', 'ADMIN_BOOTSTRAP_PROMOTE', 'USER', @uid, 'SUCCESS', JSON_OBJECT('source', 'scripts/create-admin.ps1', 'role', 'ADMIN'), UTC_TIMESTAMP(3));
COMMIT;
"@
$prevEap = $ErrorActionPreference; $ErrorActionPreference = "Continue"
$null = ($promoteSql | docker compose -p $ProjectName --env-file $envPath exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --no-defaults -u root -D "$MYSQL_DATABASE"' 2>$null)
$promCode = $LASTEXITCODE; $ErrorActionPreference = $prevEap
if ($promCode -ne 0) {
    throw "Nâng quyền ADMIN trong cơ sở dữ liệu thất bại."
}
Write-Host "[OK] Tài khoản '$normEmail' đã được kích hoạt quyền ADMIN thành công! Đăng nhập tại http://localhost:$httpPort" -ForegroundColor Green
