$ErrorActionPreference = 'Stop'

$script:PidFile = Join-Path $PSScriptRoot '.foodai-pids.json'
$script:LogDir  = Join-Path $PSScriptRoot 'logs'
$script:ModelVersion = 'foodai-scanner-v3.1'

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
    $listeners = [System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners()
    return ($Port -in $listeners.Port)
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
    $parent = Get-Process -Id $RootPid -ErrorAction SilentlyContinue
    if (!$parent) { return }
    $started = $parent.StartTime
    $children = Get-CimInstance Win32_Process -Filter "ParentProcessId=$RootPid" -ErrorAction SilentlyContinue
    foreach ($child in $children) {
        if ($child.CreationDate -ge $started) {
            Stop-ProcessTree -RootPid ([int]$child.ProcessId)
        }
    }
    if (!$parent.HasExited) {
        Stop-Process -InputObject $parent -ErrorAction Stop
        if (!$parent.WaitForExit(8000)) { throw "PID $RootPid is still running." }
    }
}

function Resolve-FoodAIBackendPort {
    foreach ($port in @(8080,8081)) {
        if (-not (Test-PortInUse $port)) { return $port }
    }
    throw 'Both backend ports 8080 and 8081 are in use. No services were started.'
}

function Get-AIResponseStatus {
    param([string]$Content)
    $health = $Content | ConvertFrom-Json
    if ($health.model_loaded -ne $true -or $health.model_version -ne $script:ModelVersion) {
        return $null
    }
    if ($health.expert_loaded -ne $true) {
        return "DEGRADED $script:ModelVersion (FoodDetector unavailable. Check the AI log and verify fooddetector.onnx.)"
    }
    return "OK $script:ModelVersion"
}

function Get-FoodAIEndpointStatus {
    param([string]$Key, [int]$BackendPort)
    try {
        switch ($Key) {
            'ai' {
                $r = Invoke-WebRequest -Uri 'http://127.0.0.1:8000/health' -UseBasicParsing -TimeoutSec 5
                return (Get-AIResponseStatus $r.Content)
            }
            'backend' {
                $r = Invoke-RestMethod -Uri "http://127.0.0.1:$BackendPort/api/health" -TimeoutSec 5
                if ($r.status -eq 'OK' -and $r.message -eq 'FoodAI Backend is running') { return 'OK' }
            }
            'frontend' {
                $r = Invoke-WebRequest -Uri 'http://127.0.0.1:5500/js/config/api-config.js' -UseBasicParsing -TimeoutSec 5
                if ($r.Content.Contains("window.FOODAI_API_BASE_URL=`"http://127.0.0.1:$BackendPort`"")) { return 'OK' }
            }
        }
    } catch {
        Write-Verbose "Waiting for $Key. $($_.Exception.Message)"
    }
    return $null
}

function Start-FoodAIComponent {
    param([hashtable]$Pids, [string]$Key, [string]$Exe, [string[]]$Arguments,
          [string]$Directory, [string]$Timestamp, [int]$TimeoutSec)
    $log = Join-Path $script:LogDir "${Key}_$Timestamp.log"
    $err = Join-Path $script:LogDir "$Key-err_$Timestamp.log"
    $process = Start-Process -FilePath $Exe -ArgumentList $Arguments -WorkingDirectory $Directory `
        -WindowStyle Hidden -PassThru -RedirectStandardOutput $log -RedirectStandardError $err
    $Pids[$Key] = New-TrackedProcess $process
    Save-Pids $Pids
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    do {
        if ($process.HasExited) { throw "$Key exited. Check $log and $err" }
        $status = Get-FoodAIEndpointStatus $Key $Pids.backendPort
        if ($status) {
            if ($status.StartsWith('DEGRADED ')) {
                Write-Warn "$Key $status (PID $($process.Id))"
            } else {
                Write-Ok "$Key ready (PID $($process.Id))"
            }
            return
        }
        Start-Sleep -Seconds 2
    } while ((Get-Date) -lt $deadline)
    throw "$Key failed its readiness check. Check $log and $err"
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

function Open-FoodAI {
    $status = Get-FoodAIEndpointStatus ai
    if ($status -eq "OK $script:ModelVersion") {
        Write-Ok "FoodAI $script:ModelVersion ready at http://127.0.0.1:5500/"
    } else {
        if (!$status) { $status = 'AI readiness could not be verified.' }
        Write-Warn "FoodAI at http://127.0.0.1:5500/ - $status"
    }
    if ($env:FOODAI_NONINTERACTIVE -ne '1') {
        Start-Process 'http://127.0.0.1:5500/'
    }
}

# START
function Start-FoodAI {
    $lock = [System.Threading.Mutex]::new($false, 'Local\FoodAI-Launcher-5500')
    try {
        try { $acquired = $lock.WaitOne(0) }
        catch [System.Threading.AbandonedMutexException] { $acquired = $true }
        if (!$acquired) { Write-Warn 'FoodAI is already starting.'; return }
        Start-FoodAIServices
    } finally {
        if ($acquired) { $lock.ReleaseMutex() }
        $lock.Dispose()
    }
}

function Start-FoodAIServices {
    Write-Banner "STARTING $script:ModelVersion"
    $root = Get-ProjectRoot
    Initialize-LogDir
    $saved = Get-SavedPids
    if ($saved) {
        $alive = @('ai','backend','frontend' | Where-Object { Test-TrackedProcessAlive $saved.$_ })
        if ($alive.Count -eq 3 -and $saved.backendPort -and
            (Get-FoodAIEndpointStatus ai $saved.backendPort) -and
            (Get-FoodAIEndpointStatus backend $saved.backendPort) -and
            (Get-FoodAIEndpointStatus frontend $saved.backendPort)) {
            Write-Ok 'Using the existing FoodAI instance.'
            Open-FoodAI
            return
        }
        if ($alive.Count) {
            throw 'A previous FoodAI instance is incomplete or outdated. Run STOP_FOODAI.bat before restarting.'
        }
        Remove-PidFile
    }

    if (-not (Test-PortInUse 3306)) { throw 'MySQL must be running on port 3306.' }
    foreach ($port in @(5500,8000)) {
        if (Test-PortInUse $port) {
            $owner = Get-PortProcess $port
            throw "Port $port is in use by $($owner.ProcessName) (PID $($owner.Id)). No services were started."
        }
    }
    $backendPort = Resolve-FoodAIBackendPort
    $python = Find-PythonForAI
    $frontendPython = Find-PythonForFrontend
    if (-not $python -or -not $frontendPython) { throw 'Set up the Python virtual environment in foodai-ai-service.' }
    $models = Join-Path $root 'foodai-ai-service\models'
    foreach ($file in @('best.pt','demo-v2.pt')) {
        if (!(Test-Path -LiteralPath (Join-Path $models $file) -PathType Leaf) -or
            (Get-Item -LiteralPath (Join-Path $models $file)).Length -lt 1000000) {
            throw "Missing YOLO weights $file. Run git lfs pull and check foodai-ai-service/README.md."
        }
    }
    foreach ($file in @('fooddetector.onnx','clip31\vision_model_quantized.onnx','clip31\labels.npy','clip31\labels.sha256')) {
        if (!(Test-Path -LiteralPath (Join-Path $models "scanner-v31\$file") -PathType Leaf)) {
            Write-Warn "Missing $file. Tray or illustration support is limited. See foodai-ai-service/README.md."
        }
    }

    # Only the launcher's child processes inherit this profile.
    $env:FOODAI_MODEL_VERSION = $script:ModelVersion
    $env:FOODAI_EXPERT = '1'
    $env:YOLO_OFFLINE = 'true'
    $env:SERVER_PORT = "$backendPort"
    $env:FOODAI_AI_BASE_URL = 'http://127.0.0.1:8000/predict'
    $env:FOODAI_AI_BASEURL = $env:FOODAI_AI_BASE_URL
    $env:FOODAI_AI_MOCK = 'false'
    $env:FOODAI_AI_FALLBACK_ENABLED = 'false'
    $env:FOODAI_CORS_ALLOWED_ORIGINS = 'http://127.0.0.1:5500,http://localhost:5500'
    $stamp = Get-Date -Format 'yyyy-MM-dd_HH-mm-ss'
    $pids = @{backendPort=$backendPort}
    try {
        Write-Step "Starting $script:ModelVersion on port 8000..."
        Start-FoodAIComponent $pids ai $python @('-m','uvicorn','app.main:app','--host','127.0.0.1','--port','8000') `
            (Join-Path $root 'foodai-ai-service') $stamp 180
        Write-Step "Starting Spring Boot on port $backendPort..."
        Start-FoodAIComponent $pids backend 'powershell.exe' @('-NoProfile','-File','config\Start-Local.ps1') `
            (Join-Path $root 'backend') $stamp 240
        Write-Step 'Starting frontend on port 5500...'
        Start-FoodAIComponent $pids frontend $frontendPython @('serve_frontend.py') $PSScriptRoot $stamp 25
    } catch {
        Write-Err $_.Exception.Message
        if ($pids.Count -gt 1) { Stop-FoodAI }
        throw
    }
    Write-Ok "Backend http://127.0.0.1:$backendPort, AI http://127.0.0.1:8000"
    Open-FoodAI
}

# STOP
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

    $failed = $false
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
                # The venv Python launcher can leave a child serving the port.
                Stop-ProcessTree -RootPid $targetPid
                Write-Ok "$($svc.Name) stopped"
            } catch {
                $failed = $true
                Write-Err "Could not stop $($svc.Name): $_"
            }
        } else {
            Write-Step "$($svc.Name) (PID: $targetPid) already exited or PID reused (skipped)"
        }
    }

    if ($failed) { throw 'Some processes could not be stopped. PID file retained for retry.' }
    Remove-PidFile
    Write-Host ""
    Write-Ok 'FoodAI services stopped.'
}

# ── STATUS ──
function Show-FoodAIStatus {
    Write-Banner 'STATUS'
    $saved = Get-SavedPids

    $backendPort = if ($saved.backendPort) { [int]$saved.backendPort } else { 8080 }
    $checks = @(
        @{ Name = 'MySQL'; Port = 3306; Key = $null }
        @{ Name = 'AI Service'; Port = 8000; Key = 'ai' }
        @{ Name = 'Backend'; Port = $backendPort; Key = 'backend' }
        @{ Name = 'Frontend'; Port = 5500; Key = 'frontend' }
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
        if ($listening -and $c.Key) {
            $health = Get-FoodAIEndpointStatus $c.Key $backendPort
            if (!$health) { $health = 'FAIL (unexpected service or version)' }
        } elseif ($listening -and $c.Name -eq 'MySQL') {
            $health = 'listening'
        }

        $listenStr = if ($listening) { 'Yes' } else { 'No' }
        Write-Host ("{0,-14} {1,-8} {2,-10} {3,-10} {4}" -f $c.Name, $c.Port, $listenStr, "$pidVal$managed", $health)
    }
    Write-Host ""
}

Export-ModuleMember -Function Start-FoodAI, Stop-FoodAI, Show-FoodAIStatus
