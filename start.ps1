param(
    [int]$Port = 0,
    [string]$ProjectName = "foodai",
    [string]$EnvFile = ".env"
)
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

function Invoke-NativeChecked([scriptblock]$Cmd, [string]$FailMessage) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        & $Cmd
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prev
    }
    if ($code -ne 0) {
        throw "$FailMessage (exit code $code)"
    }
}
function Invoke-NativeCapture([scriptblock]$Cmd) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $out = & $Cmd 2>$null
        return [PSCustomObject]@{ Output = $out; ExitCode = $LASTEXITCODE }
    } finally {
        $ErrorActionPreference = $prev
    }
}

function New-RandomHex([int]$ByteCount) {
    $bytes = New-Object byte[] $ByteCount
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return ([System.BitConverter]::ToString($bytes) -replace "-", "").ToLowerInvariant()
}

Write-Host "=== FoodAI One-Command Docker Startup ===" -ForegroundColor Cyan

# 1. Check Docker CLI & Daemon
if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    throw "Chưa cài đặt Docker. Vui lòng cài Docker Desktop và khởi động lại terminal."
}
$r = Invoke-NativeCapture { docker info }
if ($r.ExitCode -ne 0) {
    throw "Docker daemon chưa chạy. Vui lòng mở Docker Desktop rồi chạy lại .\start.ps1."
}
$r = Invoke-NativeCapture { docker compose version }
if ($r.ExitCode -ne 0) {
    throw "Docker Compose v2 không khả dụng. Vui lòng cập nhật Docker Desktop."
}

# 2. Check YOLOv8 Segmentation Model Weights (Git LFS & SHA-256)
$modelPath = Join-Path $PSScriptRoot "ai-service\models\foodai-yolov8-seg-v1.pt"
$expectedSha = "4FE690E1116E20E9F3B29F83209C9C775F16DBACEC1A9BF85733EA2FFA5ED46D"
if (-not (Test-Path $modelPath)) {
    throw "Không tìm thấy trọng số AI tại $modelPath."
}
if ((Get-Item $modelPath).Length -lt 1000000) {
    if (Get-Command git -ErrorAction SilentlyContinue) {
        Write-Host "Đang tải trọng số YOLOv8 qua Git LFS..." -ForegroundColor Yellow
        git lfs pull
    }
}
$actualSha = (Get-FileHash -Algorithm SHA256 $modelPath).Hash.ToUpperInvariant()
if ($actualSha -ne $expectedSha) {
    throw "Checksum SHA-256 của mô hình AI không khớp (có thể chưa chạy 'git lfs pull'). Expected=$expectedSha, Actual=$actualSha"
}
Write-Host "[OK] Đã xác minh mô hình YOLOv8 Segmentation (SHA-256 hợp lệ)." -ForegroundColor Green

# 3. Bootstrap .env safely on first run without printing secrets
$envPath = if ([System.IO.Path]::IsPathRooted($EnvFile)) { $EnvFile } else { Join-Path $PSScriptRoot $EnvFile }
if (-not (Test-Path $envPath)) {
    Copy-Item (Join-Path $PSScriptRoot ".env.example") $envPath
}
$envText = [System.IO.File]::ReadAllText($envPath)
$updated = $false
if ($envText -match "CHANGE_ME_STRONG_DB_PASSWORD") {
    $envText = $envText -replace "CHANGE_ME_STRONG_DB_PASSWORD", (New-RandomHex 20)
    $updated = $true
}
if ($envText -match "CHANGE_ME_STRONG_ROOT_PASSWORD") {
    $envText = $envText -replace "CHANGE_ME_STRONG_ROOT_PASSWORD", (New-RandomHex 20)
    $updated = $true
}
if ($envText -match "CHANGE_ME_AT_LEAST_64_HEX_CHARACTERS_SECRET_KEY") {
    $envText = $envText -replace "CHANGE_ME_AT_LEAST_64_HEX_CHARACTERS_SECRET_KEY", (New-RandomHex 36)
    $updated = $true
}
if ($envText -match "CHANGE_ME_INTERNAL_AI_SHARED_KEY") {
    $envText = $envText -replace "CHANGE_ME_INTERNAL_AI_SHARED_KEY", (New-RandomHex 24)
    $updated = $true
}
if ($Port -gt 0) {
    $envText = $envText -replace "(?m)^FOODAI_HTTP_PORT=.*$", "FOODAI_HTTP_PORT=$Port"
    $envText = $envText -replace "(?m)^FOODAI_CORS_ALLOWED_ORIGINS=.*$", "FOODAI_CORS_ALLOWED_ORIGINS=http://localhost:$Port,http://localhost:3000"
    $updated = $true
}
if ($updated) {
    [System.IO.File]::WriteAllText($envPath, $envText, (New-Object System.Text.UTF8Encoding($false)))
    Write-Host "[OK] Đã khởi tạo tệp cấu hình $EnvFile với khóa bí mật ngẫu nhiên an toàn." -ForegroundColor Green
}

$httpPort = 8088
if ($envText -match "(?m)^FOODAI_HTTP_PORT=(\d+)") {
    $httpPort = [int]$Matches[1]
}

# 4. Pre-verify official Docker Library base images (automatic mirror.gcr.io fallback if Docker Hub CDN drops/rate-limits)
$baseImages = @(
    "mysql:8.0",
    "python:3.11-slim",
    "maven:3.9.9-eclipse-temurin-21-alpine",
    "eclipse-temurin:21-jre-alpine",
    "nginx:1.27-alpine"
)
foreach ($img in $baseImages) {
    $chk = Invoke-NativeCapture { docker image inspect $img }
    if ($chk.ExitCode -ne 0) {
        Write-Host "Đang tải base image $img..." -ForegroundColor Cyan
        $prev = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        try {
            docker pull $img
            $pullCode = $LASTEXITCODE
            if ($pullCode -ne 0) {
                $mirrorImg = "mirror.gcr.io/library/$img"
                Write-Host "[WARN] Docker Hub CDN gặp lỗi với $img; chuyển sang Google Official Mirror ($mirrorImg)..." -ForegroundColor Yellow
                docker pull $mirrorImg
                if ($LASTEXITCODE -eq 0) {
                    docker tag $mirrorImg $img
                }
            }
        } finally {
            $ErrorActionPreference = $prev
        }
    }
}

# 5. Build and Start Docker Compose Stack (with 2-attempt retry for transient registry CDN EOFs)
Write-Host "Đang khởi dựng và bật 4 dịch vụ FoodAI (project=$ProjectName, port=$httpPort)..." -ForegroundColor Cyan
$buildOk = $false
for ($attempt = 1; $attempt -le 2; $attempt++) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        docker compose -p $ProjectName --env-file $envPath up -d --build
        $upExit = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prev
    }
    if ($upExit -eq 0) {
        $buildOk = $true
        break
    }
    if ($attempt -lt 2) {
        Write-Host "[WARN] Lần dựng $attempt gặp lỗi mạng/registry tạm thời (exit=$upExit). Thử lại sau 5 giây..." -ForegroundColor Yellow
        Start-Sleep -Seconds 5
    }
}
if (-not $buildOk) {
    throw "docker compose up thất bại sau 2 lần thử. Kiểm tra kết nối mạng hoặc dung lượng ổ đĩa."
}

# 5. Wait for all 4 services to report healthy
$services = @("mysql", "ai-service", "backend", "frontend")
$deadline = (Get-Date).AddMinutes(4)
while ((Get-Date) -lt $deadline) {
    $allHealthy = $true
    foreach ($svc in $services) {
        $cid = ((Invoke-NativeCapture { docker compose -p $ProjectName --env-file $envPath ps -q $svc }).Output | Select-Object -First 1)
        if (-not $cid) { $allHealthy = $false; break }
        $st = ((Invoke-NativeCapture { docker inspect --format "{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}" $cid }).Output | Out-String).Trim()
        if ($st -ne "healthy") { $allHealthy = $false; break }
    }
    if ($allHealthy) { break }
    Start-Sleep -Seconds 4
}

foreach ($svc in $services) {
    $cid = ((Invoke-NativeCapture { docker compose -p $ProjectName --env-file $envPath ps -q $svc }).Output | Select-Object -First 1)
    $st = if ($cid) { ((Invoke-NativeCapture { docker inspect --format "{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}" $cid }).Output | Out-String).Trim() } else { "missing" }
    if ($st -ne "healthy") {
        Write-Host "[ERROR] Dịch vụ '$svc' chưa sẵn sàng (status=$st). Nhật ký gần nhất:" -ForegroundColor Red
        (Invoke-NativeCapture { docker compose -p $ProjectName --env-file $envPath logs --tail=40 $svc }).Output | ForEach-Object { Write-Host $_ }
        throw "Khởi động FoodAI chưa hoàn tất do dịch vụ '$svc' ở trạng thái '$st'."
    }
}

Write-Host ""
Write-Host "============================================================" -ForegroundColor Green
Write-Host " FoodAI đã sẵn sàng hoạt động!" -ForegroundColor Green
Write-Host " - Giao diện Web & API hợp nhất : http://localhost:$httpPort" -ForegroundColor White
Write-Host " - Tạo tài khoản Quản trị (Admin): .\scripts\create-admin.ps1 -ProjectName $ProjectName -EnvFile $EnvFile" -ForegroundColor White
Write-Host " - Xem trạng thái hệ thống      : .\status.ps1 -ProjectName $ProjectName -EnvFile $EnvFile" -ForegroundColor White
Write-Host " - Sao lưu cơ sở dữ liệu        : .\scripts\backup-db.ps1 -ProjectName $ProjectName -EnvFile $EnvFile" -ForegroundColor White
Write-Host " - Dừng hệ thống (giữ dữ liệu)  : .\stop.ps1 -ProjectName $ProjectName -EnvFile $EnvFile" -ForegroundColor White
Write-Host "============================================================" -ForegroundColor Green
Write-Host "Ghi chú chế độ chạy độc lập (Zero-Key Portable Mode):" -ForegroundColor Yellow
Write-Host " - Lưu trữ ảnh món ăn: Tự động dùng ổ đĩa bền vững cục bộ (hoặc cấu hình CLOUDINARY_* trong .env)."
Write-Host " - Tìm quán & Bản đồ : Hoạt động ngay với OpenStreetMap Live + Leaflet (hoặc thêm GEOAPIFY_API_KEY)."
Write-Host " - Trợ lý dinh dưỡng : Hoạt động ngay với bộ suy luận tất định nội bộ (hoặc thêm GEMINI_API_KEY)."
