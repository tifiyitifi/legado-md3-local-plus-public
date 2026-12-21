#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Install a locally staged Local+ APK from dist/<version>/.

The APK is chosen by the device ABI (exact ABI first, universal as fallback).
Package, version, label and signature are verified, downgrade and split/
universal mixing are blocked, then adb install -r is executed and the
installed version is read back.

No uninstall fallback is performed: signature conflicts or downgrades require
an explicit manual uninstall, which erases app data.
#>
param(
    [string]$Version,
    [ValidateSet('core', 'comic')]
    [string]$Product = 'core',
    [ValidateSet('auto', 'arm64-v8a', 'armeabi-v7a', 'universal')]
    [string]$Abi = 'auto',
    [string]$ApkDir,
    [string]$Serial,
    [switch]$DryRun,
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$SdkRoot = $env:ANDROID_HOME,
    [string]$Root = (Split-Path -Parent $PSScriptRoot)
)

$ErrorActionPreference = 'Stop'
$Root = [System.IO.Path]::GetFullPath($Root)

function Fail([string]$message) {
    throw $message
}

if (-not $SdkRoot) { $SdkRoot = $env:ANDROID_SDK_ROOT }
if (-not $SdkRoot) { Fail 'Android SDK path is required' }

if (-not $ApkDir) {
    if (-not $Version) {
        if (-not (Test-Path -LiteralPath (Join-Path $Root 'dist'))) { Fail 'dist/ does not exist; build APKs first' }
        $latest = Get-ChildItem -LiteralPath (Join-Path $Root 'dist') -Directory -Filter 'v*' |
            Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if (-not $latest) { Fail 'no dist/v* release directory found; build APKs first' }
        $ApkDir = $latest.FullName
    } else {
        $ApkDir = Join-Path $Root "dist/v$Version"
    }
} elseif (-not [System.IO.Path]::IsPathRooted($ApkDir)) {
    $ApkDir = Join-Path $Root $ApkDir
}
$ApkDir = [System.IO.Path]::GetFullPath($ApkDir)
if (-not (Test-Path -LiteralPath $ApkDir)) { Fail "release directory not found: $ApkDir" }

if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    if ($DryRun) { Write-Host 'install-apk: WARN adb not found; dry run uses universal' }
    else { Fail 'adb not found' }
}

$devices = @()
if (Get-Command adb -ErrorAction SilentlyContinue) {
    $devices = @(& adb devices 2>$null | Select-Object -Skip 1 | Where-Object { $_ -match '\sdevice$' } | ForEach-Object { ($_ -split '\s+')[0] })
}
if (-not $DryRun -or $Serial) {
    if (-not $Serial) {
        if ($devices.Count -eq 0) { Fail 'no ready device; connect a device or use -DryRun' }
        if ($devices.Count -gt 1) { Fail 'multiple devices connected; use -Serial' }
        $Serial = $devices[0]
    } elseif ($devices -notcontains $Serial) {
        Fail "device $Serial is not ready"
    }
}

$deviceAbi = $null
if ($Serial) {
    $deviceAbi = (& adb -s $Serial shell getprop ro.product.cpu.abi 2>$null).Trim()
    if ($deviceAbi -notin @('arm64-v8a', 'armeabi-v7a')) {
        $abilist = (& adb -s $Serial shell getprop ro.product.cpu.abilist 2>$null).Trim().Split(',')
        $deviceAbi = $abilist | Where-Object { $_ -in @('arm64-v8a', 'armeabi-v7a') } | Select-Object -First 1
    }
}

if ($Abi -eq 'auto') {
    if ($deviceAbi -in @('arm64-v8a', 'armeabi-v7a')) {
        if (Test-Path -LiteralPath (Join-Path $ApkDir "$Product/$deviceAbi")) { $Abi = $deviceAbi }
        else { $Abi = 'universal' }
    } else {
        $Abi = 'universal'
        if ($DryRun) { Write-Host 'install-apk: no device ABI detected; dry run selects universal' }
    }
}

$productDir = Join-Path $ApkDir "$Product/$Abi"
if (-not (Test-Path -LiteralPath $productDir)) {
    if ($Abi -ne 'universal' -and (Test-Path -LiteralPath (Join-Path $ApkDir "$Product/universal"))) {
        Write-Host "install-apk: $Abi APK is missing, falling back to universal"
        $Abi = 'universal'
        $productDir = Join-Path $ApkDir "$Product/universal"
    } else {
        Fail "no $Product/$Abi APK under $ApkDir"
    }
}

$apkFiles = @(Get-ChildItem -LiteralPath $productDir -Filter '*.apk' -File)
if ($apkFiles.Count -ne 1) { Fail "expected exactly one APK in $productDir, found $($apkFiles.Count)" }
$apk = $apkFiles[0]

$sumsPath = Join-Path $ApkDir 'SHA256SUMS.txt'
if (Test-Path -LiteralPath $sumsPath) {
    $relative = "$Product/$Abi/$($apk.Name)"
    $expectedLine = Get-Content -LiteralPath $sumsPath | Where-Object { $_ -match "\s$([regex]::Escape($relative))$" } | Select-Object -First 1
    if (-not $expectedLine) { Fail "SHA256SUMS.txt has no entry for $relative" }
    $expectedHash = ($expectedLine -split '\s+')[0].ToLowerInvariant()
    $actualHash = (Get-FileHash -LiteralPath $apk.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($expectedHash -ne $actualHash) { Fail "SHA256 mismatch for $relative" }
} else {
    Write-Host 'install-apk: WARN SHA256SUMS.txt is missing; checksum not verified'
}

if (-not $JavaHome) {
    $java = (Get-Command java -ErrorAction SilentlyContinue).Source
    if ($java) { $JavaHome = Split-Path -Parent (Split-Path -Parent $java) }
}
if (-not $JavaHome) { Fail 'JDK 21 is required for apksigner' }

$env:JAVA_HOME = $JavaHome
$env:PATH = "$JavaHome\bin;$env:PATH"
$env:ANDROID_HOME = $SdkRoot
$env:ANDROID_SDK_ROOT = $SdkRoot

Write-Host "install-apk: $($apk.FullName)"
& pwsh -NoProfile -File (Join-Path $Root 'scripts/check-apk-identity.ps1') -ApkPath $apk.FullName -SdkRoot $SdkRoot -JavaHome $JavaHome
if ($LASTEXITCODE -ne 0) { Fail 'APK identity check failed' }

if ($DryRun) {
    Write-Host "install-apk: DRY RUN product=$Product abi=$Abi deviceAbi=$deviceAbi serial=$Serial"
    exit 0
}

& pwsh -NoProfile -File (Join-Path $Root 'scripts/check-apk-install.ps1') -ApkPath $apk.FullName -Serial $Serial -SdkRoot $SdkRoot
if ($LASTEXITCODE -ne 0) { Fail 'pre-install check failed' }

& adb -s $Serial install -r $apk.FullName
if ($LASTEXITCODE -ne 0) {
    Fail 'adb install failed; signature conflict or downgrade requires an explicit manual uninstall (erases app data)'
}

$package = 'io.legato.localplus'
$dump = (& adb -s $Serial shell dumpsys package $package 2>$null) -join "`n"
if ($dump -notmatch 'versionCode=([0-9]+)') { Fail 'installed package not found after install' }
$installedCode = [int]$Matches[1]
if ($dump -notmatch 'versionName=([^\s]+)') { Fail 'installed versionName not found' }
$installedName = $Matches[1]

$badging = (& (Join-Path $SdkRoot 'build-tools/37.0.0/aapt.exe') dump badging $apk.FullName 2>&1) -join "`n"
if ($badging -notmatch "versionCode='([^']+)'") { Fail 'pending versionCode not found' }
$pendingCode = [int]$Matches[1]
if ($badging -notmatch "versionName='([^']*)'") { Fail 'pending versionName not found' }
$pendingName = $Matches[1]
if ($installedName -ne $pendingName -or $installedCode -ne $pendingCode) {
    Fail "readback mismatch: installed $installedName/$installedCode, pending $pendingName/$pendingCode"
}

Write-Host "install-apk: installed $package $installedName ($installedCode) on $Serial"
exit 0
