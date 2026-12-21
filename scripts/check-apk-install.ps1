#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Pre-install guard for Local+ APKs. Checks package/version downgrade and
universal-vs-split versionCode mixing. Does not modify the device.
#>
param(
    [Parameter(Mandatory = $true)]
    [string]$ApkPath,
    [string]$Serial,
    [string]$SdkRoot
)

$ErrorActionPreference = 'Stop'

function Fail([string]$message) {
    Write-Host "check-apk-install: BLOCK: $message"
    exit 1
}

if (-not (Test-Path -LiteralPath $ApkPath)) { Fail 'APK does not exist' }
if (-not $SdkRoot) { $SdkRoot = $env:ANDROID_HOME }
if (-not $SdkRoot) { $SdkRoot = $env:ANDROID_SDK_ROOT }
if (-not $SdkRoot) { Fail 'Android SDK path is not configured' }
$aapt = Join-Path $SdkRoot 'build-tools/37.0.0/aapt.exe'
if (-not (Test-Path -LiteralPath $aapt)) { Fail 'aapt 37.0.0 not found' }
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) { Fail 'adb not found' }

$badging = (& $aapt dump badging $ApkPath 2>&1) -join "`n"
if ($badging -notmatch "package: name='([^']+)'") { Fail 'package name not found' }
$package = $Matches[1]
if ($badging -notmatch "versionCode='([^']+)'") { Fail 'versionCode not found' }
$pendingCode = [int]$Matches[1]
if ($badging -notmatch "versionName='([^']*)'") { Fail 'versionName not found' }
$pendingName = $Matches[1]

$devices = @(& adb devices 2>$null | Select-Object -Skip 1 | Where-Object { $_ -match '\sdevice$' } | ForEach-Object { ($_ -split '\s+')[0] })
if (-not $Serial) {
    if ($devices.Count -eq 0) {
        Write-Host "check-apk-install: no device; APK inspection only ($package $pendingName/$pendingCode)"
        exit 0
    }
    if ($devices.Count -gt 1) { Fail 'multiple devices connected; use -Serial' }
    $Serial = $devices[0]
} elseif ($devices -notcontains $Serial) { Fail 'selected device is not ready' }

$dump = (& adb -s $Serial shell dumpsys package $package 2>$null) -join "`n"
if ($dump -notmatch 'versionCode=([0-9]+)') {
    Write-Host "check-apk-install: $package is not installed on $Serial"
    exit 0
}
$installedCode = [int]$Matches[1]
if ($installedCode -gt $pendingCode) {
    Fail "downgrade blocked: installed $installedCode > pending $pendingCode (uninstall would erase data)"
}

$name = Split-Path -Leaf $ApkPath
$abi = if ($name -match '_(arm64-v8a|armeabi-v7a|universal)_') { $Matches[1] } else { 'unknown' }
if ($pendingName -match '-dev\.([0-9]+)-upstream-\d+\.\d+\.\d+') {
    $expectedCode = 10000 + [int]$Matches[1]
    if ($pendingCode -ne $expectedCode) {
        Fail "versionCode $pendingCode does not match versionName base $expectedCode"
    }
} elseif ($pendingName -match '-upstream-\d+\.\d+\.\d+') {
    $stampPath = Join-Path (Split-Path -Parent $PSScriptRoot) 'localplus-version.properties'
    if (Test-Path -LiteralPath $stampPath) {
        $releaseN = $null
        foreach ($line in Get-Content -LiteralPath $stampPath -Encoding UTF8) {
            if ($line -match '^RELEASE_N\s*=\s*([1-9][0-9]*)$') { $releaseN = [int]$Matches[1] }
        }
        if ($null -ne $releaseN) {
            $expectedCode = 10000 + $releaseN
            if ($pendingCode -ne $expectedCode) {
                Fail "versionCode $pendingCode does not match RELEASE_N=$releaseN ($expectedCode)"
            }
        }
    }
}

$installedSplits = @()
if ($dump -match 'splits=\[([^\]]*)\]') {
    $installedSplits = @($Matches[1] -split ',\s*' | Where-Object { $_ -match '\.apk$' })
}
$pendingIsSplit = $abi -in @('arm64-v8a', 'armeabi-v7a')
$installedIsSplit = $installedSplits.Count -gt 0
if ($installedIsSplit -and -not $pendingIsSplit) {
    Fail 'installed package uses split APKs; a universal APK would leave stale splits. Uninstall explicitly (erases app data) first.'
}
if (-not $installedIsSplit -and $pendingIsSplit) {
    Fail 'installed package is universal; a split APK would mix install modes. Uninstall explicitly (erases app data) first.'
}
if ($installedIsSplit -and $pendingIsSplit) {
    $expectedSplit = if ($abi -eq 'arm64-v8a') { 'arm64_v8a' } else { 'armeabi_v7a' }
    if (-not ($installedSplits | Where-Object { $_ -match $expectedSplit })) {
        Fail "installed split ABI does not match pending $abi"
    }
}

Write-Host "check-apk-install: safe ($package installed=$installedCode pending=$pendingCode abi=$abi splits=$($installedSplits.Count))"
exit 0
