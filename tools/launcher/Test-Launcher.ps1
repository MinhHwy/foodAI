$ErrorActionPreference = "Stop"
$module = Import-Module (Join-Path $PSScriptRoot "FoodAI-Launcher.psm1") -Force -PassThru
& $module {
    function Test-PortInUse([int]$Port) { return $Port -in $script:busyPorts }
    $script:busyPorts = @()
    if ((Resolve-FoodAIBackendPort) -ne 8080) {throw "Wrong primary backend"}
    $script:busyPorts = @(8080)
    if ((Resolve-FoodAIBackendPort) -ne 8081) {throw "Fallback for Apache failed"}
    $script:busyPorts = @(8080,8081)
    $blocked = $false
    try { $null=Resolve-FoodAIBackendPort } catch { $blocked = $true }
    if (!$blocked) {throw "No free backend port should stop before launch"}
    $script:aiHealth = '{"model_loaded":true,"model_version":"foodai-scanner-v3.1","expert_loaded":true}'
    function Invoke-WebRequest { return @{Content=$script:aiHealth} }
    if ((Get-FoodAIEndpointStatus ai) -ne "OK $script:ModelVersion") {throw "V3.1 not ready"}
    foreach ($json in @(
        '{"model_loaded":true,"model_version":"foodai-scanner-v3.1","expert_loaded":false}',
        '{"model_loaded":true,"model_version":"foodai-scanner-v3.1"}'
    )) {
        $script:aiHealth = $json
        if ((Get-FoodAIEndpointStatus ai) -notlike 'DEGRADED*FoodDetector unavailable*') {
            throw "FoodDetector outage was not reported"
        }
    }
    foreach ($json in @('{"model_loaded":false,"model_version":"foodai-scanner-v3.1"}','{"model_loaded":true}', '{"model_loaded":true,"model_version":"foodai-yolov8-v1"}')) {
        $script:aiHealth = $json
        if (Get-FoodAIEndpointStatus ai) {throw "Wrong model was accepted"}
    }
    $entry = New-TrackedProcess (Get-Process -Id $PID)
    if (!(Test-TrackedProcessAlive $entry)) {throw "Missing owning process"}
    $entry.startTimeTicks += 123456
    if (Test-TrackedProcessAlive $entry) {throw "Wrong start time accepted"}
    Write-Output 'PASS backend auto-selection, both ports busy, V3.1 health and FoodDetector outage, stale PID'
}
