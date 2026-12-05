param([switch]$ReadOnlyCheck)
$ErrorActionPreference = 'Stop'
$backendDirectory = Split-Path -Parent $PSScriptRoot
$stagingUrl = 'jdbc:mysql://127.0.0.1:3306/foodai_staging?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Ho_Chi_Minh'
$localProperties = Join-Path $PSScriptRoot 'application.properties'
if (-not (Test-Path -LiteralPath $localProperties)) {
    # New clone only: never replace an existing local key/configuration.
    $random = New-Object byte[] 64
    $generator = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $generator.GetBytes($random) } finally { $generator.Dispose() }
    $newKey = [BitConverter]::ToString($random).Replace('-', '').ToLowerInvariant()
    $bytes = [Text.Encoding]::UTF8.GetBytes("# Private local JWT; do not commit.`nfoodai.jwt.secret=$newKey`n")
    $file = [IO.File]::Open($localProperties, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write)
    try { $file.Write($bytes, 0, $bytes.Length) } finally { $file.Dispose() }
    $newKey = $null
    Write-Host 'Created a private local JWT key for this new checkout; value not displayed.'
}
$secretLine = Get-Content -LiteralPath $localProperties -Encoding UTF8 |
    Where-Object { $_ -match '^foodai\.jwt\.secret=' } | Select-Object -First 1
if (-not $secretLine) { throw 'Local foodai.jwt.secret is missing.' }
$localSecret = $secretLine.Substring($secretLine.IndexOf('=') + 1)
if ([Text.Encoding]::UTF8.GetByteCount($localSecret) -lt 32) {
    throw 'Local foodai.jwt.secret must be at least 32 UTF-8 bytes.'
}
$additionalLocations = @()
$credentialsFile = Join-Path $PSScriptRoot 'credentials.local.properties'
if (Test-Path -LiteralPath $credentialsFile) {
    $additionalLocations += ([Uri]$credentialsFile).AbsoluteUri
}
$additionalLocations += ([Uri]$localProperties).AbsoluteUri
$geoapifyFile = Join-Path $PSScriptRoot 'geoapify.local.properties'
if (Test-Path -LiteralPath $geoapifyFile) {
    $additionalLocations += ([Uri]$geoapifyFile).AbsoluteUri
}
$environmentOverrides = @{
    FOODAI_JWT_SECRET = $localSecret
    DB_URL = $stagingUrl
    SPRING_DATASOURCE_URL = $stagingUrl
    SPRING_CONFIG_ADDITIONAL_LOCATION = $additionalLocations -join ','
}
$previousEnvironment = @{}
# Do not allow Maven/JVM diagnostics to dump environment secrets, or external
# launch arguments to replace the guarded main class. Profiles still load normally.
foreach ($name in @('MAVEN_ARGS', 'MAVEN_OPTS', 'JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS', '_JAVA_OPTIONS')) {
    if ([Environment]::GetEnvironmentVariable($name, 'Process')) {
        throw "$name is set. Review/clear this launch override before using the guarded local launcher. Value not displayed."
    }
}
if ($env:SPRING_DATASOURCE_URL -and $env:SPRING_DATASOURCE_URL -ne $stagingUrl) {
    Write-Host 'Overriding SPRING_DATASOURCE_URL for this process: staging is mandatory.'
}
foreach ($command in @('java', 'javac')) {
    if (-not (Get-Command $command -ErrorAction SilentlyContinue)) { throw "$command is required (JDK 21)." }
}
$backendExitCode = 1
try {
    foreach ($name in $environmentOverrides.Keys) {
        $previousEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
        [Environment]::SetEnvironmentVariable($name, $environmentOverrides[$name], 'Process')
    }
    Push-Location $backendDirectory
    try {
        # Resolve the actual runtime classpath through Maven; never guess jars.
        & .\mvnw.cmd -q -DskipTests compile org.apache.maven.plugins:maven-dependency-plugin:3.10.0:build-classpath '-DincludeScope=runtime' '-Dmdep.outputFile=target/local-runtime-classpath.txt'
        if ($LASTEXITCODE -ne 0) { throw 'Maven compile/classpath preparation failed; backend was not started.' }
        $dependencyClasspath = (Get-Content -LiteralPath 'target/local-runtime-classpath.txt' -Raw).Trim()
        $launcherClasses = Join-Path $backendDirectory 'target/local-launcher'
        [void](New-Item -ItemType Directory -Path $launcherClasses -Force)
        $classpath = (Join-Path $backendDirectory 'target/classes') + [IO.Path]::PathSeparator + $dependencyClasspath
        & javac -encoding UTF-8 -cp $classpath -d $launcherClasses (Join-Path $PSScriptRoot 'LocalStagingLauncher.java')
        if ($LASTEXITCODE -ne 0) { throw 'Local datasource guard compilation failed; backend was not started.' }
        $classpath = $launcherClasses + [IO.Path]::PathSeparator + $classpath
        # CLI properties take priority over config files, profiles and JSON.
        # The guard also checks the effective Environment and actual DataSource.
        $checkArguments = @()
        if ($ReadOnlyCheck) {
            $checkArguments = @('--spring.datasource.hikari.read-only=true', '--server.port=0')
        }
        & java -cp $classpath LocalStagingLauncher @checkArguments `
            '--spring.profiles.active=local' `
            "--spring.datasource.url=$stagingUrl" `
            '--spring.jpa.hibernate.ddl-auto=validate' `
            '--spring.sql.init.mode=never' '--spring.flyway.enabled=false' '--spring.liquibase.enabled=false' `
            '--server.address=127.0.0.1' '--debug=false' '--trace=false' `
            '--logging.level.root=INFO' '--logging.level.org.springframework=INFO' `
            '--logging.level.org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration=ERROR' `
            '--logging.level.com.zaxxer.hikari=INFO' '--spring.jpa.show-sql=false'
        $backendExitCode = $LASTEXITCODE
    } finally {
        Pop-Location
    }
} finally {
    foreach ($name in $previousEnvironment.Keys) {
        [Environment]::SetEnvironmentVariable($name, $previousEnvironment[$name], 'Process')
    }
    $localSecret = $null
}
exit $backendExitCode
