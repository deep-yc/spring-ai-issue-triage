#!/usr/bin/env pwsh
<#
.SYNOPSIS
    One-click launcher for the issue-triage service.

.DESCRIPTION
    Checks the JDK, loads .env, rebuilds with Maven when needed, then starts the service.

    ASCII only on purpose: Windows PowerShell 5.1 decodes .ps1 as the OEM code page
    unless the file carries a UTF-8 BOM, so non-ASCII text here would break parsing.

.PARAMETER Eval
    Do not start the server; run the offline evaluation instead.

.PARAMETER Limit
    With -Eval, evaluate only the first N items.

.PARAMETER Rebuild
    Force a Maven rebuild.

.PARAMETER SkipBuild
    Use the existing jar without rebuilding.

.EXAMPLE
    .\start.ps1

.EXAMPLE
    .\start.ps1 -Eval -Limit 5
#>
[CmdletBinding()]
param(
    [switch]$Eval,
    [int]$Limit = 0,
    [switch]$Rebuild,
    [switch]$SkipBuild
)

$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$svc = Join-Path $root 'service'
$jar = Join-Path $svc 'target\triage-service-0.1.0.jar'

function Step($m) { Write-Host "==> $m" -ForegroundColor Cyan }
function Ok($m) { Write-Host "    $m" -ForegroundColor Green }
function Warn($m) { Write-Host "    ! $m" -ForegroundColor Yellow }
function Die($m) { Write-Host "    x $m" -ForegroundColor Red; exit 1 }

# ---------- 1. JDK ----------
Step "Checking JDK"
$javaExe = $null
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    $javaExe = Join-Path $env:JAVA_HOME 'bin\java.exe'
} else {
    $cmd = Get-Command java -ErrorAction SilentlyContinue
    if ($cmd) { $javaExe = $cmd.Source }
}
if (-not $javaExe) { Die "Java not found. Install JDK 21+ and set JAVA_HOME." }

# Read the version from $JAVA_HOME/release instead of parsing `java -version`:
# the latter writes to stderr, which ErrorActionPreference can swallow.
$major = 0
if ($env:JAVA_HOME) {
    $releaseFile = Join-Path $env:JAVA_HOME 'release'
    if (Test-Path $releaseFile) {
        $hit = Select-String -Path $releaseFile -Pattern '^JAVA_VERSION="(\d+)' -ErrorAction SilentlyContinue |
            Select-Object -First 1
        if ($hit) { $major = [int]$hit.Matches[0].Groups[1].Value }
    }
}
if ($major -eq 0) {
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $verText = (& $javaExe -version 2>&1 | Out-String)
    $ErrorActionPreference = $prevEap
    if ($verText -match 'version "(\d+)') { $major = [int]$matches[1] }
}

if ($major -eq 0) {
    Warn "Could not determine the Java version (continuing anyway)"
} elseif ($major -lt 21) {
    Warn "Java $major (21+ recommended)"
} else {
    Ok "Java $major"
}

# ---------- 2. config ----------
Step "Loading configuration"
$envFile = Join-Path $root '.env'
if (Test-Path $envFile) {
    foreach ($line in (Get-Content $envFile -Encoding UTF8)) {
        if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$') {
            $k = $matches[1]
            $v = $matches[2].Trim().Trim('"').Trim("'")
            if (-not [Environment]::GetEnvironmentVariable($k)) {
                Set-Item -Path "env:$k" -Value $v
            }
        }
    }
    Ok ".env loaded"
} else {
    Warn "No .env found (optional; /api/similar works without a key)"
}

if (-not $env:TRIAGE_LLM_API_KEY -and $env:DEEPSEEK_API_KEY) {
    $env:TRIAGE_LLM_API_KEY = $env:DEEPSEEK_API_KEY
}
if (-not $env:TRIAGE_LLM_API_KEY) {
    Warn "TRIAGE_LLM_API_KEY is missing: /api/triage will fail, /api/similar still works"
} else {
    Ok "API key ready"
}

# ---------- 3. data ----------
Step "Checking data files"
$issues = Join-Path $root 'data\issues.jsonl'
$fewshot = Join-Path $root 'data\fewshot_v1.jsonl'
if (-not (Test-Path $issues)) {
    Die "Missing data\issues.jsonl. Run: python scripts\fetch_issues.py --repo spring-projects/spring-ai --out data/issues.jsonl"
}
if (-not (Test-Path $fewshot)) {
    Die "Missing data\fewshot_v1.jsonl. Run: python scripts\run_all.py --only dataset"
}
$env:TRIAGE_ISSUES = $issues
$env:TRIAGE_FEWSHOT = $fewshot
$env:TRIAGE_EVAL = Join-Path $root 'data\split_type_test_nonempty.jsonl'
Ok ("issues.jsonl  " + [math]::Round((Get-Item $issues).Length / 1MB, 1) + " MB")

if ($Eval -and -not (Test-Path $env:TRIAGE_EVAL)) {
    Die "Missing eval set data\split_type_test_nonempty.jsonl. Run: python scripts\run_all.py --only dataset"
}

# ---------- 4. build ----------
if (-not $SkipBuild) {
    Step "Checking build"
    $needBuild = $Rebuild -or (-not (Test-Path $jar))
    if (-not $needBuild) {
        $jarTime = (Get-Item $jar).LastWriteTime
        $newer = Get-ChildItem (Join-Path $svc 'src') -Recurse -File |
            Where-Object { $_.LastWriteTime -gt $jarTime } | Select-Object -First 1
        if ($newer) { $needBuild = $true; Ok "Sources changed, rebuild needed" }
    }
    if ($needBuild) {
        if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) {
            Die "mvn not found. Install Maven, or pass -SkipBuild to use the existing jar."
        }
        Push-Location $svc
        try {
            $prevEap2 = $ErrorActionPreference
            $ErrorActionPreference = 'Continue'
            & mvn -B -q -DskipTests package
            $code = $LASTEXITCODE
            $ErrorActionPreference = $prevEap2
            if ($code -ne 0) { Die "Maven build failed" }
        } finally { Pop-Location }
        Ok "Build finished"
    } else {
        Ok "jar is up to date"
    }
}

# ---------- 5. run ----------
$javaArgs = @('-jar', $jar)
if ($Eval) {
    $javaArgs += '--spring.profiles.active=eval'
    if ($Limit -gt 0) { $javaArgs += "--limit=$Limit" }
} else {
    $javaArgs += '--server.port=8080'
}

Push-Location $svc
try {
    # Native processes write logs to stderr; Stop mode would treat that as fatal.
    $ErrorActionPreference = 'Continue'
    if ($Eval) {
        if ($Limit -gt 0) {
            Step "Running offline evaluation (first $Limit items)"
        } else {
            Step "Running offline evaluation (all 146 items)"
        }
        & $javaExe @javaArgs
    } else {
        Write-Host ""
        Write-Host "  Starting triage service on :8080 ..." -ForegroundColor Cyan
        Write-Host ""
        Write-Host "    POST  http://localhost:8080/api/triage" -ForegroundColor Gray
        Write-Host "    GET   http://localhost:8080/api/similar?q=ollama%20timeout&k=3" -ForegroundColor Gray
        Write-Host "    GET   http://localhost:8080/api/stats" -ForegroundColor Gray
        Write-Host "    GET   http://localhost:8080/actuator/health" -ForegroundColor Gray
        Write-Host ""
        Write-Host "    Press Ctrl+C to stop" -ForegroundColor Gray
        Write-Host ""
        & $javaExe @javaArgs
    }
} finally {
    Pop-Location
}
