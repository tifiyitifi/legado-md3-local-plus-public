#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Check the fixed Local+ toolchain without writing machine-specific values into
the repository. Exit 0 ready, 1 missing/mismatched requirement.
#>
param([string]$Root = (Split-Path -Parent $PSScriptRoot))

$ErrorActionPreference = 'Stop'
$Root = [System.IO.Path]::GetFullPath($Root)
$failures = New-Object System.Collections.Generic.List[string]

function Check([bool]$condition, [string]$message) {
    if ($condition) { Write-Host "OK: $message" }
    else { Write-Host "FAIL: $message"; $script:failures.Add($message) | Out-Null }
}

Push-Location $Root
try {
    $javaHome = $env:JAVA_HOME
    $java = if ($javaHome) { Join-Path $javaHome 'bin/java.exe' } else { (Get-Command java -ErrorAction SilentlyContinue).Source }
    Check ([bool]$java) 'JDK 21 is available'
    if ($java) {
        $version = (& $java -version 2>&1 | Select-Object -First 1)
        Check ($version -match 'version "21\.') 'JDK major version is 21'
        Check (-not [string]::IsNullOrWhiteSpace($javaHome)) 'JAVA_HOME is set'
    }

    $sdk = $env:ANDROID_HOME
    if (-not $sdk) { $sdk = $env:ANDROID_SDK_ROOT }
    if (-not $sdk -and (Test-Path -LiteralPath 'local.properties')) {
        $line = Get-Content -LiteralPath 'local.properties' | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
        if ($line) { $sdk = $line.Substring(8).Replace('\\:', ':').Replace('\\\\', '\') }
    }
    Check (-not [string]::IsNullOrWhiteSpace($sdk)) 'Android SDK path is configured'
    if ($sdk) {
        Check (Test-Path -LiteralPath (Join-Path $sdk 'platforms/android-37.2/android.jar')) 'Android SDK Platform 37.2 is installed'
        Check (Test-Path -LiteralPath (Join-Path $sdk 'build-tools/37.0.0/apksigner.bat')) 'Build Tools 37.0.0 is installed'
    }

    $adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
    if (-not $adb -and $sdk) {
        $adbName = if ($env:OS -eq 'Windows_NT') { 'adb.exe' } else { 'adb' }
        $candidate = Join-Path $sdk "platform-tools/$adbName"
        if (Test-Path -LiteralPath $candidate) { $adb = $candidate }
    }
    Check ([bool]$adb) 'adb is available'
    Check (Test-Path -LiteralPath 'AGENTS.localplus.md') 'AGENTS.localplus.md exists'
    Check (Test-Path -LiteralPath 'keystore/debug.keystore') 'fixed debug keystore exists'
    Check ((& git config --local --get core.hooksPath 2>$null) -eq '.githooks') 'Local+ git hooks are installed'

    $shallow = (& git rev-parse --is-shallow-repository 2>$null)
    Check ($shallow -eq 'false') 'git checkout has full history'

    if ($env:OS -eq 'Windows_NT') {
        $gradleHome = $env:GRADLE_USER_HOME
        if (-not $gradleHome) { $gradleHome = Join-Path $env:USERPROFILE '.gradle' }
        $projectDrive = [System.IO.Path]::GetPathRoot($Root)
        $gradleDrive = [System.IO.Path]::GetPathRoot($gradleHome)
        Check ($projectDrive.Equals($gradleDrive, [StringComparison]::OrdinalIgnoreCase)) 'GRADLE_USER_HOME and project are on the same drive (KSP requirement)'
    }

    if ($failures.Count -gt 0) {
        Write-Host "check-env: FAIL ($($failures.Count))"
        exit 1
    }
    Write-Host 'check-env: ready'
    exit 0
} finally { Pop-Location }
