#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Inspect a Local+ APK: file name, package, version, label and debug signature.
Exit 0 valid, 1 invalid/missing tool.
#>
param(
    [Parameter(Mandatory = $true)]
    [string]$ApkPath,
    [string]$SdkRoot,
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$ExpectedCertSha256,
    [switch]$Quiet
)

$ErrorActionPreference = 'Stop'
$debugFingerprint = '55476A8D79A2F13FED7CA5A472AA32FECD874634244120649752D3EB6818133C'

function Fail([string]$message) {
    if (-not $Quiet) { Write-Host "check-apk-identity: FAIL: $message" }
    exit 1
}

if (-not (Test-Path -LiteralPath $ApkPath)) { Fail 'APK does not exist' }
$name = Split-Path -Leaf $ApkPath
if ($name -notmatch '^legado-md3-local-plus_(.+)_(core|comic)_(universal|arm64-v8a|armeabi-v7a)_(debug|release|noR8)\.apk$') {
    Fail 'APK file name does not match the Local+ naming contract'
}
$versionFromName = $Matches[1]
$product = $Matches[2]
$abi = $Matches[3]
$buildType = $Matches[4]

if (-not $SdkRoot) { $SdkRoot = $env:ANDROID_HOME }
if (-not $SdkRoot) { $SdkRoot = $env:ANDROID_SDK_ROOT }
if (-not $SdkRoot) {
    $root = Split-Path -Parent $PSScriptRoot
    $local = Join-Path $root 'local.properties'
    if (Test-Path -LiteralPath $local) {
        $line = Get-Content -LiteralPath $local | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
        if ($line) { $SdkRoot = $line.Substring(8).Replace('\\:', ':').Replace('\\\\', '\') }
    }
}
if (-not $SdkRoot) { Fail 'Android SDK path is not configured' }
if (-not $JavaHome) {
    $java = (Get-Command java -ErrorAction SilentlyContinue).Source
    if ($java) { $JavaHome = Split-Path -Parent (Split-Path -Parent $java) }
}
if (-not $JavaHome) { Fail 'JDK 21 is required for apksigner' }
$env:JAVA_HOME = $JavaHome
$env:PATH = "$JavaHome\bin;$env:PATH"

$aapt = Join-Path $SdkRoot 'build-tools/37.0.0/aapt.exe'
$apksigner = Join-Path $SdkRoot 'build-tools/37.0.0/apksigner.bat'
if (-not (Test-Path -LiteralPath $aapt)) { Fail 'aapt 37.0.0 not found' }
if (-not (Test-Path -LiteralPath $apksigner)) { Fail 'apksigner 37.0.0 not found' }

$badging = (& $aapt dump badging $ApkPath 2>&1) -join "`n"
if ($LASTEXITCODE -ne 0) { Fail 'aapt could not read the APK' }
if ($badging -notmatch "package: name='([^']+)'") { Fail 'package name not found' }
$package = $Matches[1]
if ($badging -notmatch "versionCode='([^']+)'") { Fail 'versionCode not found' }
$versionCode = $Matches[1]
if ($badging -notmatch "versionName='([^']*)'") { Fail 'versionName not found' }
$versionName = $Matches[1]
$label = ''
if ($badging -match "application-label:'([^']*)'") { $label = $Matches[1] }

$expectedPackage = if ($buildType -eq 'debug') { 'io.legato.localplus.debug' } else { 'io.legato.localplus' }
if ($package -ne $expectedPackage) { Fail "unexpected package $package" }
if ($versionName -notmatch '-upstream-\d+\.\d+\.\d+') { Fail 'versionName lacks the Local+ upstream marker' }
if ($versionName -ne $versionFromName) { Fail 'versionName differs from the file name' }
if ($label -ne 'Legado MD3 Local+') { Fail "unexpected application label '$label'" }

$certs = (& $apksigner verify --print-certs $ApkPath 2>&1) -join "`n"
if ($LASTEXITCODE -ne 0) { Fail 'APK signature verification failed' }
$fingerprint = ''
if ($certs -match 'SHA-256 digest:\s*([0-9A-Fa-f:]+)') { $fingerprint = $Matches[1].Replace(':', '') }
if ($buildType -eq 'debug' -and $fingerprint -ne $debugFingerprint) {
    Fail 'debug signature does not match the committed keystore'
}
if ($buildType -ne 'debug') {
    if ($fingerprint -eq $debugFingerprint) {
        Fail 'release APK is signed with the debug keystore'
    }
    if ($ExpectedCertSha256) {
        $expected = $ExpectedCertSha256.Replace(':', '').ToUpperInvariant()
        if ($fingerprint -ne $expected) { Fail "release signature $fingerprint does not match expected $expected" }
    }
}

if (-not $Quiet) {
    Write-Host "check-apk-identity: $name"
    Write-Host "  package=$package version=$versionName ($versionCode) product=$product abi=$abi build=$buildType"
    Write-Host "  certSha256=$fingerprint"
}
exit 0
