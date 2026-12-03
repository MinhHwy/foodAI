$ErrorActionPreference = 'Stop'

$script:PidFile = Join-Path $PSScriptRoot '.foodai-pids.json'
$script:LogDir  = Join-Path $PSScriptRoot 'logs'

function Get-ProjectRoot {
    $root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
    if (-not (Test-Path (Join-Path $root 'backend'))) {
        throw "Cannot locate project root from $PSScriptRoot"
    }
    return $root
}

function Write-Step { param([string]$Msg) Write-Host "  -> $Msg" -ForegroundColor Cyan }
function Write-Ok   { param([string]$Msg) Write-Host "  [OK] $Msg" -ForegroundColor Green }
function Write-Err  { param([string]$Msg) Write-Host "  [ERROR] $Msg" -ForegroundColor Red }
function Write-Warn { param([string]$Msg) Write-Host "  [WARN] $Msg" -ForegroundColor Yellow }
function Write-Banner { param([string]$Title)
    Write-Host ""
    Write-Host ("=" * 60) -ForegroundColor White
    Write-Host "  FoodAI - $Title" -ForegroundColor White
    Write-Host ("=" * 60) -ForegroundColor White
    Write-Host ""
}

function New-TrackedProcess {
    param([System.Diagnostics.Process]$Process)
    return @{
        pid            = $Process.Id
        processName    = $Process.ProcessName
        startTimeTicks = $Process.StartTime.ToUniversalTime().Ticks
    }
}

function Save-Pids {
    param([hashtable]$Pids)
    $Pids | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath $script:PidFile -Encoding UTF8
}

function Get-SavedPids {
    if (Test-Path $script:PidFile) {
        return Get-Content -LiteralPath $script:PidFile -Raw | ConvertFrom-Json
    }
    return $null
}

function Remove-PidFile {
    if (Test-Path $script:PidFile) { Remove-Item $script:PidFile -Force }
}

function Test-PortInUse {
    param([int]$Port)
    $conn = Get-NetTCPConnection -LocalPort $Port -ErrorAction SilentlyContinue |
        Where-Object { $_.State -eq 'Listen' }
    return ($null -ne $conn)
}

function Get-PortProcess {
    param([int]$Port)
    $conn = Get-NetTCPConnection -LocalPort $Port -ErrorAction SilentlyContinue |
        Where-Object { $_.State -eq 'Listen' } | Select-Object -First 1
    if ($conn) {
        return Get-Process -Id $conn.OwningProcess -ErrorAction SilentlyContinue
    }
    return $null
}

function Test-TrackedProcessAlive {
    param($Entry)
    if (-not $Entry) { return $false }
    $targetPid = if ($Entry -is [int] -or $Entry -is [long]) { [int]$Entry } elseif ($Entry.pid) { [int]$Entry.pid } else { 0 }
    if ($targetPid -le 0) { return $false }
    $p = Get-Process -Id $targetPid -ErrorAction SilentlyContinue
    if (-not $p -or $p.HasExited) { return $false }
    if ($Entry.processName -and ($p.ProcessName -ne $Entry.processName)) { return $false }
    if ($Entry.startTimeTicks) {
        try {
            if ($p.StartTime.ToUniversalTime().Ticks -ne [long]$Entry.startTimeTicks) { return $false }
        } catch {
            return $false
        }
    }
    return $true
}

function Stop-ProcessTree {
    param([int]$RootPid)
    $children = Get-CimInstance Win32_Process -Filter "ParentProcessId=$RootPid" -ErrorAction SilentlyContinue
    foreach ($child in $children) {
        Stop-ProcessTree -RootPid ([int]$child.ProcessId)
    }
    try { Stop-Process -Id $RootPid -Force -ErrorAction SilentlyContinue } catch {}
}

function Test-HttpReady {
    param([string]$Url, [int]$TimeoutSec = 60, [int]$IntervalSec = 3)
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    while ((Get-Date) -lt $deadline) {
        try {
            $r = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 5 -ErrorAction Stop
            if ($r.StatusCode -ge 200 -and $r.StatusCode -lt 500) { return $true }
        } catch {}
        Start-Sleep -Seconds $IntervalSec
    }
    return $false
}

function Initialize-LogDir {
    if (-not (Test-Path $script:LogDir)) {
        [void](New-Item -ItemType Directory -Path $script:LogDir -Force)
    }
}

function Test-RealPython {
    param([string]$PythonPath)
    if (-not $PythonPath -or ($PythonPath -like '*\WindowsApps\*')) { return $false }
    try {
        $out = & $PythonPath -c "import sys; print(sys.version_info[0])" 2>$null
        return ($LASTEXITCODE -eq 0 -and $out -eq '3')
    } catch {
        return $false
    }
}

# ── RESOLVE PYTHON ──
function Find-PythonForAI {
    $root = Get-ProjectRoot
    # Check monorepo ai-service venv first
    $monoVenv = Join-Path $root 'foodai-ai-service\venv\Scripts\python.exe'
    if (Test-Path $monoVenv) { return $monoVenv }
    # Check standalone ai-service venv (parent directory)
    $standaloneVenv = (Resolve-Path (Join-Path $root '..\foodai-ai-service\venv\Scripts\python.exe') -ErrorAction SilentlyContinue)
    if ($standaloneVenv -and (Test-Path $standaloneVenv)) { return $standaloneVenv.Path }
    # Fallback to real system python
    $sysCmds = Get-Command python -All -ErrorAction SilentlyContinue
    foreach ($cmd in $sysCmds) {
        if (Test-RealPython $cmd.Source) { return $cmd.Source }
    }
    return $null
}

function Find-PythonForFrontend {
    $sysCmds = Get-Command python -All -ErrorAction SilentlyContinue
    foreach ($cmd in $sysCmds) {
        if (Test-RealPython $cmd.Source) { return $cmd.Source }
    }
    return (Find-PythonForAI)
}

# ── START ──
function Start-FoodAI {
    Write-Banner 'STARTING'
    $root = Get-ProjectRoot
    Initialize-LogDir
    $timestamp = Get-Date -Format 'yyyy-MM-dd_HH-mm-ss'

    # Check if already running
    $saved = Get-SavedPids
    if ($saved) {
        $anyAlive = $false
        foreach ($prop in @('ai','backend','frontend')) {
            $entry = $saved.$prop
            if (Test-TrackedProcessAlive $entry) { $anyAlive = $true }
        }
        if ($anyAlive) {
            Write-Warn "FoodAI services are already running. Use STATUS to check or STOP first."
            Show-FoodAIStatus
            return
        }
        Remove-PidFile
    }

    $pids = @{}

    # ── 1. MySQL check ──
    Write-Step 'Checking MySQL on port 3306...'
    if (-not (Test-PortInUse 3306)) {
        Write-Err 'MySQL is not running on port 3306. Please start MySQL first.'
        return
    }
    Write-Ok 'MySQL is listening on port 3306'

    # ── 2. AI Service (port 8000) ──
    Write-Step 'Starting AI Service on port 8000...'
    if (Test-PortInUse 8000) {
        $proc = Get-PortProcess 8000
        $name = if ($proc) { $proc.ProcessName } else { 'unknown' }
        Write-Err "Port 8000 is already in use by $name (PID: $($proc.Id)). Cannot start AI Service."
        return
    }
    $python = Find-PythonForAI
    if (-not $python) {
        Write-Err 'No Python interpreter found. Set up a venv in foodai-ai-service/.'
        return
    }
    Write-Step "Using Python: $python"
    $aiDir = Join-Path $root 'foodai-ai-service'
    $aiLog = Join-Path $script:LogDir "ai-service_$timestamp.log"
    $aiProc = Start-Process -FilePath $python -ArgumentList '-m','uvicorn','app.main:app','--host','127.0.0.1','--port','8000' `
        -WorkingDirectory $aiDir -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput $aiLog -RedirectStandardError (Join-Path $script:LogDir "ai-service-err_$timestamp.log")
    $pids['ai'] = New-TrackedProcess $aiProc
    Save-Pids $pids
    Write-Step "AI Service started (PID: $($aiProc.Id)), waiting for readiness..."
    if (Test-HttpReady 'http://127.0.0.1:8000/docs' -TimeoutSec 90 -IntervalSec 3) {
        Write-Ok 'AI Service is ready on http://127.0.0.1:8000'
    } else {
        Write-Err 'AI Service did not become ready within 90s. Check logs.'
        Write-Step "Log: $aiLog"
    }

    # ── 3. Spring Boot Backend (port 8080) ──
    Write-Step 'Starting Spring Boot Backend on port 8080...'
    if (Test-PortInUse 8080) {
        $proc = Get-PortProcess 8080
        $name = if ($proc) { $proc.ProcessName } else { 'unknown' }
        Write-Err "Port 8080 is already in use by $name (PID: $($proc.Id)). Cannot start Backend."
        return
    }
    $backendDir = Join-Path $root 'backend'
    $backendLog = Join-Path $script:LogDir "backend_$timestamp.log"
    $backendProc = Start-Process -FilePath 'powershell.exe' `
        -ArgumentList '-NoProfile','-ExecutionPolicy','Bypass','-File',(Join-Path $backendDir 'config\Start-Local.ps1') `
        -WorkingDirectory $backendDir -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput $backendLog -RedirectStandardError (Join-Path $script:LogDir "backend-err_$timestamp.log")
    $pids['backend'] = New-TrackedProcess $backendProc
    Save-Pids $pids
    Write-Step "Backend started (PID: $($backendProc.Id)), waiting for readiness..."
    if (Test-HttpReady 'http://127.0.0.1:8080/api/health' -TimeoutSec 120 -IntervalSec 3) {
        Write-Ok 'Backend is ready on http://127.0.0.1:8080'
    } else {
        Write-Warn 'Backend may still be starting. Check logs.'
        Write-Step "Log: $backendLog"
    }

    # ── 4. Frontend (port 5500) ──
    Write-Step 'Starting Frontend on port 5500...'
    if (Test-PortInUse 5500) {
        $proc = Get-PortProcess 5500
        $name = if ($proc) { $proc.ProcessName } else { 'unknown' }
        Write-Err "Port 5500 is already in use by $name (PID: $($proc.Id)). Cannot start Frontend."
        return
    }
    $frontendPython = Find-PythonForFrontend
    if (-not $frontendPython) {
        Write-Err 'Python not found. Cannot serve frontend.'
        return
    }
    Write-Step "Using Python: $frontendPython"
    $frontendLog = Join-Path $script:LogDir "frontend_$timestamp.log"
    $frontendProc = Start-Process -FilePath $frontendPython `
        -ArgumentList '-m','http.server','5500','--bind','127.0.0.1','--directory',(Join-Path $root 'frontend') `
        -WorkingDirectory $root -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput $frontendLog -RedirectStandardError (Join-Path $script:LogDir "frontend-err_$timestamp.log")
    $pids['frontend'] = New-TrackedProcess $frontendProc
    Save-Pids $pids
    Write-Step "Frontend started (PID: $($frontendProc.Id)), checking readiness..."
    if (Test-HttpReady 'http://127.0.0.1:5500/' -TimeoutSec 15 -IntervalSec 2) {
        Write-Ok 'Frontend is ready on http://127.0.0.1:5500'
    } else {
        Write-Warn 'Frontend may still be starting.'
    }

    # Save PIDs
    Save-Pids $pids

    # Summary
    Write-Host ""
    Write-Host ("=" * 60) -ForegroundColor Green
    Write-Host "  FoodAI is starting up!" -ForegroundColor Green
    Write-Host "  Frontend : http://127.0.0.1:5500" -ForegroundColor White
    Write-Host "  Backend  : http://127.0.0.1:8080" -ForegroundColor White
    Write-Host "  AI Svc   : http://127.0.0.1:8000" -ForegroundColor White
    Write-Host "  Logs     : $($script:LogDir)" -ForegroundColor DarkGray
    Write-Host ("=" * 60) -ForegroundColor Green
    Write-Host ""

    # Open browser
    Write-Step 'Opening browser...'
    Start-Process 'http://127.0.0.1:5500'
}

# ── STOP ──
function Stop-FoodAI {
    Write-Banner 'STOPPING'
    $saved = Get-SavedPids
    if (-not $saved) {
        Write-Warn 'No FoodAI launcher PID file found. Nothing to stop.'
        return
    }

    $services = @(
        @{ Name = 'Frontend';   Key = 'frontend' }
        @{ Name = 'Backend';    Key = 'backend' }
        @{ Name = 'AI Service'; Key = 'ai' }
    )

    foreach ($svc in $services) {
        $entry = $saved.($svc.Key)
        $targetPid = if ($entry -is [int] -or $entry -is [long]) { [int]$entry } elseif ($entry -and $entry.pid) { [int]$entry.pid } else { 0 }
        if (-not $targetPid) {
            Write-Step "$($svc.Name): no PID recorded"
            continue
        }
        if (Test-TrackedProcessAlive $entry) {
            Write-Step "Stopping $($svc.Name) (PID: $targetPid)..."
            try {
                if ($svc.Key -eq 'backend') {
                    Stop-ProcessTree -RootPid $targetPid
                } else {
                    Stop-Process -Id $targetPid -Force -ErrorAction SilentlyContinue
                }
                Write-Ok "$($svc.Name) stopped"
            } catch {
                Write-Err "Could not stop $($svc.Name): $_"
            }
        } else {
            Write-Step "$($svc.Name) (PID: $targetPid) already exited or PID reused (skipped)"
        }
    }

    Remove-PidFile
    Write-Host ""
    Write-Ok 'FoodAI services stopped.'
}

# ── STATUS ──
function Show-FoodAIStatus {
    Write-Banner 'STATUS'
    $saved = Get-SavedPids

    $checks = @(
        @{ Name = 'MySQL';      Port = 3306; Key = $null;       HealthUrl = $null }
        @{ Name = 'AI Service'; Port = 8000; Key = 'ai';        HealthUrl = 'http://127.0.0.1:8000/docs' }
        @{ Name = 'Backend';    Port = 8080; Key = 'backend';   HealthUrl = 'http://127.0.0.1:8080/api/health' }
        @{ Name = 'Frontend';   Port = 5500; Key = 'frontend';  HealthUrl = 'http://127.0.0.1:5500/' }
    )

    Write-Host ("{0,-14} {1,-8} {2,-10} {3,-10} {4}" -f 'Service','Port','Listening','PID','Health')
    Write-Host ("{0,-14} {1,-8} {2,-10} {3,-10} {4}" -f '-------','----','---------','---','------')

    foreach ($c in $checks) {
        $listening = Test-PortInUse $c.Port
        $pidVal = '-'
        $managed = ''
        if ($c.Key -and $saved) {
            $entry = $saved.($c.Key)
            $sPid = if ($entry -is [int] -or $entry -is [long]) { [int]$entry } elseif ($entry -and $entry.pid) { [int]$entry.pid } else { 0 }
            if ($sPid) {
                if (Test-TrackedProcessAlive $entry) { $pidVal = "$sPid"; $managed = ' (managed)' }
                else { $pidVal = "$sPid (dead)" }
            }
        } elseif ($c.Name -eq 'MySQL' -and $listening) {
            $proc = Get-PortProcess 3306
            if ($proc) { $pidVal = "$($proc.Id)" }
        }

        $health = '-'
        if ($listening -and $c.HealthUrl) {
            try {
                $r = Invoke-WebRequest -Uri $c.HealthUrl -UseBasicParsing -TimeoutSec 5 -ErrorAction Stop
                $health = "OK ($($r.StatusCode))"
            } catch {
                $health = 'FAIL'
            }
        } elseif ($listening -and $c.Name -eq 'MySQL') {
            $health = 'listening'
        }

        $listenStr = if ($listening) { 'Yes' } else { 'No' }
        Write-Host ("{0,-14} {1,-8} {2,-10} {3,-10} {4}" -f $c.Name, $c.Port, $listenStr, "$pidVal$managed", $health)
    }
    Write-Host ""
}

Export-ModuleMember -Function Start-FoodAI, Stop-FoodAI, Show-FoodAIStatus
