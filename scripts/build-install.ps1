#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Build, identify, optionally install, and verify a Local+ APK.
Modeled on the Aves build/install flow; no uninstall fallback is performed.

Before building, removes project-root java_pid*.hprof heap dumps and stale APKs
in the target variant output directory. After staging, keeps only the newest N
(default 1) APK per product/mode under dist/; dist/v<version>/ bundles are not
touched. Use -DryRun to preview the removals without deleting anything.
#>
param(
    [ValidateSet('debug', 'noR8', 'release')]
    [string]$Mode = 'debug',
    [ValidateSet('core', 'comic')]
    [string]$Product = 'core',
    [string]$Serial,
    [switch]$DryRun,
    [switch]$NoInstall,
    [ValidateRange(1, 10)]
    [int]$KeepDistApks = 1,
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$SdkRoot = $env:ANDROID_HOME,
    [string]$Root = (Split-Path -Parent $PSScriptRoot)
)

$ErrorActionPreference = 'Stop'
$Root = [System.IO.Path]::GetFullPath($Root)
$productTask = if ($Product -eq 'core') { 'AppCore' } else { 'AppComic' }
$variantName = if ($Product -eq 'core') { 'appCore' } else { 'appComic' }
$buildTypeTask = switch ($Mode) {
    'debug' { 'Debug' }
    'noR8' { 'NoR8' }
    'release' { 'Release' }
}
$task = ":app:assemble${productTask}${buildTypeTask}"
$splitFlag = if ($Mode -eq 'debug') { 'false' } else { 'true' }

function Format-SizeMB([long]$Bytes) {
    return [math]::Round($Bytes / 1MB, 1)
}

function Remove-HeapDumps([string]$ProjectRoot, [switch]$Preview) {
    $dumps = @(Get-ChildItem -LiteralPath $ProjectRoot -Filter 'java_pid*.hprof' -File -Force -ErrorAction SilentlyContinue)
    foreach ($dump in $dumps) {
        $size = Format-SizeMB $dump.Length
        if ($Preview) {
            Write-Host "would remove heap dump: $($dump.Name) ($size MB)"
        } else {
            Remove-Item -LiteralPath $dump.FullName -Force
            Write-Host "removed heap dump: $($dump.Name) ($size MB)"
        }
    }
}

function Clear-OutputApks([string]$OutputDir, [switch]$Preview) {
    if (-not (Test-Path -LiteralPath $OutputDir)) { return }
    $apks = @(Get-ChildItem -LiteralPath $OutputDir -Filter '*.apk' -File -ErrorAction SilentlyContinue)
    foreach ($apk in $apks) {
        $size = Format-SizeMB $apk.Length
        if ($Preview) {
            Write-Host "would remove stale build output: $($apk.Name) ($size MB)"
        } else {
            Remove-Item -LiteralPath $apk.FullName -Force
            Write-Host "removed stale build output: $($apk.Name) ($size MB)"
        }
    }
}

function Limit-DistApks([string]$DistDir, [string]$Pattern, [string]$KeepApk, [int]$KeepCount, [switch]$Preview) {
    $kept = New-Object System.Collections.Generic.List[string]
    if (Test-Path -LiteralPath $KeepApk) {
        $kept.Add((Get-Item -LiteralPath $KeepApk).FullName)
    }
    if (-not (Test-Path -LiteralPath $DistDir)) { return @() }
    $candidates = @(Get-ChildItem -LiteralPath $DistDir -Filter $Pattern -File -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending)
    foreach ($apk in $candidates) {
        if ($kept.Count -ge $KeepCount) { break }
        if (-not $kept.Contains($apk.FullName)) { $kept.Add($apk.FullName) }
    }
    foreach ($apk in $candidates) {
        if ($kept.Contains($apk.FullName)) { continue }
        $size = Format-SizeMB $apk.Length
        if ($Preview) {
            Write-Host "would remove old dist APK: $($apk.Name) ($size MB)"
        } else {
            Remove-Item -LiteralPath $apk.FullName -Force
            Write-Host "removed old dist APK: $($apk.Name) ($size MB)"
        }
    }
    return @($kept | ForEach-Object { Get-Item -LiteralPath $_ -ErrorAction SilentlyContinue })
}

if (-not $JavaHome) { throw 'JAVA_HOME/JAVA 21 is required' }
if (-not $SdkRoot) { $SdkRoot = $env:ANDROID_SDK_ROOT }
if (-not $SdkRoot) {
    $local = Join-Path $Root 'local.properties'
    if (Test-Path -LiteralPath $local) {
        $line = Get-Content -LiteralPath $local | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
        if ($line) { $SdkRoot = $line.Substring(8).Replace('\\:', ':').Replace('\\\\', '\') }
    }
}
if (-not $SdkRoot) { throw 'Android SDK path is required' }
if ($env:OS -eq 'Windows_NT') {
    $gradleHome = $env:GRADLE_USER_HOME
    if (-not $gradleHome) { throw 'GRADLE_USER_HOME must be set on the same drive as the project (KSP requirement)' }
    if ([System.IO.Path]::GetPathRoot($Root) -ne [System.IO.Path]::GetPathRoot($gradleHome)) {
        throw 'GRADLE_USER_HOME and project must be on the same drive (KSP requirement)'
    }
}

$env:JAVA_HOME = $JavaHome
$env:ANDROID_HOME = $SdkRoot
$env:ANDROID_SDK_ROOT = $SdkRoot
$env:PATH = "$JavaHome\bin;$env:PATH"
$env:BUILD_TIME_UTC = [DateTime]::UtcNow.ToString('o')
$sha = [System.Security.Cryptography.SHA256]::Create()
try {
    $hostBytes = [System.Text.Encoding]::UTF8.GetBytes("$env:COMPUTERNAME|legado-md3-local-plus")
    $env:BUILD_HOST_HASH = ([BitConverter]::ToString($sha.ComputeHash($hostBytes)) -replace '-', '').Substring(0, 16).ToLowerInvariant()
} finally { $sha.Dispose() }
$env:GIT_BRANCH = (& git -C $Root rev-parse --abbrev-ref HEAD).Trim()

Push-Location $Root
try {
    if ($DryRun) {
        Write-Host "task=$task"
        Write-Host "enableAbiSplits=$splitFlag"
        Write-Host "product=$Product mode=$Mode install=$(-not $NoInstall)"
        Write-Host "keepDistApks=$KeepDistApks (per product/mode)"
        Write-Host "BUILD_TIME_UTC=$env:BUILD_TIME_UTC"
        Write-Host "BUILD_HOST_HASH=$env:BUILD_HOST_HASH"
        Remove-HeapDumps -ProjectRoot $Root -Preview
        Clear-OutputApks -OutputDir (Join-Path $Root "app/build/outputs/apk/$variantName/$Mode") -Preview
        exit 0
    }

    $uiForks = Join-Path $Root 'build/ui-forks/maven'
    if (-not (Test-Path -LiteralPath $uiForks)) {
        Write-Host 'Preparing pinned UI forks...'
        & python scripts/prepare-ui-forks.py
        if ($LASTEXITCODE -ne 0) { throw 'prepare-ui-forks.py failed' }
    }

    $outputDir = Join-Path $Root "app/build/outputs/apk/$variantName/$Mode"
    Remove-HeapDumps -ProjectRoot $Root
    Clear-OutputApks -OutputDir $outputDir

    Write-Host "Building $task (enableAbiSplits=$splitFlag)..."
    & .\gradlew.bat $task "-PenableAbiSplits=$splitFlag" --no-configuration-cache --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed' }

    $candidates = @(Get-ChildItem -LiteralPath $outputDir -Filter "legado-md3-local-plus_*_${Product}_*_${Mode}.apk" -File -ErrorAction SilentlyContinue)
    if ($candidates.Count -eq 0) { throw "no Local+ APK found in $outputDir" }

    $selected = $null
    if ($Mode -eq 'debug') {
        $selected = $candidates | Where-Object { $_.Name -match '_universal_' } | Select-Object -First 1
    } elseif (-not $NoInstall) {
        if (-not (Get-Command adb -ErrorAction SilentlyContinue)) { throw 'adb not found' }
        $devices = @(& adb devices 2>$null | Select-Object -Skip 1 | Where-Object { $_ -match '\sdevice$' } | ForEach-Object { ($_ -split '\s+')[0] })
        if (-not $Serial) {
            if ($devices.Count -eq 0) { throw 'no ready device; use -NoInstall or connect a device' }
            if ($devices.Count -gt 1) { throw 'multiple devices connected; use -Serial' }
            $Serial = $devices[0]
        }
        $abi = (& adb -s $Serial shell getprop ro.product.cpu.abi 2>$null).Trim()
        if ($abi -notin @('arm64-v8a', 'armeabi-v7a')) {
            $abilist = (& adb -s $Serial shell getprop ro.product.cpu.abilist 2>$null).Trim().Split(',')
            $abi = $abilist | Where-Object { $_ -in @('arm64-v8a', 'armeabi-v7a') } | Select-Object -First 1
        }
        if ($abi) { $selected = $candidates | Where-Object { $_.Name -match "_${abi}_" } | Select-Object -First 1 }
        if (-not $selected) { $selected = $candidates | Where-Object { $_.Name -match '_universal_' } | Select-Object -First 1 }
    } else {
        $selected = $candidates | Where-Object { $_.Name -match '_universal_' } | Select-Object -First 1
        if (-not $selected) { $selected = $candidates | Select-Object -First 1 }
    }
    if (-not $selected) { throw 'unable to select an APK for the target ABI' }

    $dist = Join-Path $Root 'dist'
    New-Item -ItemType Directory -Path $dist -Force | Out-Null
    $distApk = Join-Path $dist $selected.Name
    Copy-Item -LiteralPath $selected.FullName -Destination $distApk -Force

    $distPattern = "legado-md3-local-plus_*_${Product}_*_${Mode}.apk"
    $kept = @(Limit-DistApks -DistDir $dist -Pattern $distPattern -KeepApk $distApk -KeepCount $KeepDistApks)
    $sumLines = foreach ($apk in $kept) {
        $apkHash = (Get-FileHash -LiteralPath $apk.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
        "$apkHash  $($apk.Name)"
    }
    Set-Content -LiteralPath (Join-Path $dist 'SHA256SUMS.txt') -Value $sumLines -Encoding ASCII
    $hash = (Get-FileHash -LiteralPath $distApk -Algorithm SHA256).Hash.ToLowerInvariant()

    & pwsh -NoProfile -File scripts/check-apk-identity.ps1 -ApkPath $distApk
    if ($LASTEXITCODE -ne 0) { throw 'APK identity check failed' }

    if (-not $NoInstall) {
        & pwsh -NoProfile -File scripts/check-apk-install.ps1 -ApkPath $distApk -Serial $Serial
        if ($LASTEXITCODE -ne 0) { throw 'pre-install check failed' }
        & adb -s $Serial install -r $distApk
        if ($LASTEXITCODE -ne 0) {
            throw 'adb install failed; signature conflict or downgrade requires explicit uninstall (erases app data)'
        }
        $package = if ($Mode -eq 'debug') { 'io.legato.localplus.debug' } else { 'io.legato.localplus' }
        $dump = (& adb -s $Serial shell dumpsys package $package 2>$null) -join "`n"
        if ($dump -notmatch 'versionCode=([0-9]+)') { throw 'installed package not found after install' }
        $installedCode = $Matches[1]
        if ($dump -notmatch 'versionName=([^\s]+)') { throw 'installed versionName not found' }
        $installedName = $Matches[1]
        Write-Host "installed $package versionName=$installedName versionCode=$installedCode"
    }

    Write-Host "APK: $distApk"
    Write-Host "SHA256: $hash"
    exit 0
} catch {
    Write-Host "build-install: FAIL: $($_.Exception.Message)"
    exit 1
} finally { Pop-Location }
