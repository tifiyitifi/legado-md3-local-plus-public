#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Release gate for Local+ APK releases.

Fast gate (default): clean tree, version stamp/tag, identity, divergence,
privacy, optional gitleaks, release signing, and one real release build.
Full gate (-Full): the fast gate plus the full unit suite, lint and Local+
coverage verification (slow).

Exit 0 ready to release, 1 blocked. Writes a JSON report when -JsonPath is set.
#>
param(
    [switch]$Full,
    [switch]$SkipBuild,
    [switch]$AllowDirty,
    [switch]$SkipCommitCount,
    [switch]$Mirror,
    [string]$JsonPath,
    [string]$SigningProperties,
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$SdkRoot = $env:ANDROID_HOME,
    [string]$GradleHome = $env:GRADLE_USER_HOME,
    [string]$Root = (Split-Path -Parent $PSScriptRoot)
)

$ErrorActionPreference = 'Stop'
$Root = [System.IO.Path]::GetFullPath($Root)
$script:Results = New-Object System.Collections.Generic.List[object]
$script:Failed = $false

function Add-Result([string]$Name, [string]$Status, [string]$Detail) {
    $script:Results.Add([pscustomobject]@{ name = $Name; status = $Status; detail = $Detail }) | Out-Null
    $prefix = switch ($Status) { 'pass' { 'OK  ' } 'warn' { 'WARN' } default { 'FAIL' } }
    $suffix = if ($Detail) { ": $Detail" } else { '' }
    Write-Host ("{0} {1}{2}" -f $prefix, $Name, $suffix)
    if ($Status -eq 'fail') { $script:Failed = $true }
}

function Invoke-Step([string]$Name, [scriptblock]$Action) {
    try {
        & $Action
        Add-Result $Name 'pass' ''
    } catch {
        Add-Result $Name 'fail' $_.Exception.Message
    }
}

function Read-Properties([string]$Path) {
    $map = @{}
    if (-not (Test-Path -LiteralPath $Path)) { return $map }
    foreach ($line in Get-Content -LiteralPath $Path -Encoding UTF8) {
        $text = $line.Trim()
        if (-not $text -or $text.StartsWith('#') -or $text.StartsWith('!')) { continue }
        $index = $text.IndexOf('=')
        if ($index -lt 1) { continue }
        $map[$text.Substring(0, $index).Trim()] = $text.Substring($index + 1).Trim()
    }
    return $map
}

function Run-Script([string]$Relative, [string[]]$Arguments) {
    $scriptPath = Join-Path $Root $Relative
    & pwsh -NoProfile -File $scriptPath @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Relative failed with exit code $LASTEXITCODE" }
}

if (-not $JavaHome -and -not $Mirror) { throw 'JAVA_HOME/JDK 21 is required' }
if (-not $SdkRoot) { $SdkRoot = $env:ANDROID_SDK_ROOT }
if (-not $SdkRoot) {
    $local = Join-Path $Root 'local.properties'
    if (Test-Path -LiteralPath $local) {
        $line = Get-Content -LiteralPath $local | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
        if ($line) { $SdkRoot = $line.Substring(8).Replace('\\:', ':').Replace('\\\\', '\') }
    }
}
if (-not $SdkRoot -and -not $Mirror) { throw 'Android SDK path is required' }
if (-not $GradleHome) { $GradleHome = Join-Path (Split-Path -Parent $Root) '.gradle-home' }

if ($JavaHome) { $env:JAVA_HOME = $JavaHome }
if ($SdkRoot) {
    $env:ANDROID_HOME = $SdkRoot
    $env:ANDROID_SDK_ROOT = $SdkRoot
}
$env:GRADLE_USER_HOME = $GradleHome
if ($JavaHome) { $env:PATH = "$JavaHome\bin;$env:PATH" }

Push-Location $Root
try {
    if ($Mirror) {
        Add-Result 'environment' 'warn' 'mirror mode: build toolchain not required'
    } else {
        Invoke-Step 'environment' {
            Run-Script 'scripts/check-env.ps1' @()
        }
    }

    $head = (& git rev-parse HEAD).Trim()
    $branch = (& git rev-parse --abbrev-ref HEAD).Trim()
    $commitCount = [int]((& git rev-list --count HEAD).Trim())

    Invoke-Step 'git history' {
        if ((& git rev-parse --is-shallow-repository).Trim() -eq 'true') {
            throw 'shallow clone; full history is required'
        }
    }
    if ($branch -in @('main', 'squash-release')) {
        Add-Result 'release branch' 'pass' $branch
    } else {
        Add-Result 'release branch' 'warn' "on $branch (main or squash-release is expected)"
    }

    if ($AllowDirty) {
        Add-Result 'working tree' 'warn' 'dirty-tree check skipped (-AllowDirty)'
    } else {
        Invoke-Step 'working tree' {
            $status = @(& git status --porcelain --untracked-files=normal)
            if ($status.Count -gt 0) {
                throw "working tree is not clean: $($status -join '; ')"
            }
        }
    }

    $versionName = $null
    $versionCode = $null
    $script:releaseN = $null
    Invoke-Step 'version stamp' {
        $stampPath = Join-Path $Root 'localplus-version.properties'
        if (-not (Test-Path -LiteralPath $stampPath)) {
            throw 'localplus-version.properties is missing; run scripts/write-version-stamp.ps1'
        }
        $stamp = Read-Properties $stampPath
        $name = $stamp['VERSION_NAME']
        $code = $stamp['VERSION_CODE']
        $sha = $stamp['GIT_SHA']
        $releaseNText = $stamp['RELEASE_N']
        $localVersion = $null
        $baseVersion = $null
        if ($name -match '^(\d+\.\d+\.\d+)-upstream-(\d+\.\d+\.\d+)$') {
            $localVersion = $Matches[1]
            $baseVersion = $Matches[2]
        } else {
            throw "invalid VERSION_NAME '$name'; expected <localVersion>-upstream-<major>.<minor>.<patch>"
        }
        if (-not $code) { throw 'VERSION_CODE is missing' }
        if ($releaseNText -and $releaseNText -notmatch '^[1-9][0-9]*$') {
            throw "RELEASE_N must be a positive integer, got '$releaseNText'"
        }
        $releaseN = if ($releaseNText) { [int]$releaseNText } else { [int]$code - 10000 }
        if ($releaseN -lt 1) { throw "VERSION_CODE $code does not contain a positive RELEASE_N" }
        if ([int]$code -ne 10000 + $releaseN) {
            throw "VERSION_CODE $code must equal 10000 + RELEASE_N ($(10000 + $releaseN))"
        }

        $upstream = Read-Properties (Join-Path $Root 'app/version.properties')
        $upstreamVersion = "$($upstream['VERSION_MAJOR']).$($upstream['VERSION_MINOR']).$($upstream['VERSION_PATCH'])"
        if ($baseVersion -ne $upstreamVersion) {
            throw "VERSION_NAME upstream $baseVersion does not match app/version.properties $upstreamVersion"
        }
        $localParts = $localVersion.Split('.')
        $upstreamParts = $upstreamVersion.Split('.')
        $expectedLocalMajor = [int]$upstreamParts[0]
        $expectedLocalMinor = [int]$upstreamParts[1] + 1
        if ([int]$localParts[0] -ne $expectedLocalMajor -or [int]$localParts[1] -ne $expectedLocalMinor) {
            throw "VERSION_NAME local version $localVersion must be $expectedLocalMajor.$expectedLocalMinor.<patch> for upstream $upstreamVersion"
        }
        if ($stamp['LOCAL_VERSION'] -and $stamp['LOCAL_VERSION'] -ne $localVersion) {
            throw "LOCAL_VERSION $($stamp['LOCAL_VERSION']) does not match VERSION_NAME $name"
        }
        if ($stamp['UPSTREAM_VERSION'] -and $stamp['UPSTREAM_VERSION'] -ne $baseVersion) {
            throw "UPSTREAM_VERSION $($stamp['UPSTREAM_VERSION']) does not match VERSION_NAME $name"
        }
        if (-not $SkipCommitCount -and -not $Mirror -and $commitCount -ne $releaseN) {
            Add-Result 'version commit count' 'warn' "commit count $commitCount differs from RELEASE_N=$releaseN; the stamp is authoritative"
        }
        if ($sha) {
            if ($sha -notmatch '^[0-9a-f]{40}$') { throw 'GIT_SHA is not a full lowercase SHA' }
            & git cat-file -e "$sha^{commit}" 2>$null
            if ($LASTEXITCODE -ne 0) {
                if ($Mirror) {
                    Write-Host "     note: mirror does not contain stamp source $($sha.Substring(0,12))"
                } else {
                    Add-Result 'version source sha' 'warn' "GIT_SHA $sha is not present in this clone"
                }
            } elseif ($sha -ne $head) {
                & git merge-base --is-ancestor $sha $head
                if ($LASTEXITCODE -ne 0) {
                    Add-Result 'version source sha' 'warn' "GIT_SHA $sha is not an ancestor of HEAD"
                } else {
                    Write-Host "     note: stamp source $($sha.Substring(0,12)) differs from HEAD $($head.Substring(0,12))"
                }
            }
        }

        $tag = "v$name"
        $existing = @(& git tag --list $tag)
        if ($existing.Count -gt 0) {
            $tagSha = (& git rev-list -n 1 $tag).Trim()
            if ($tagSha -ne $head) { throw "tag $tag already exists on $tagSha" }
            Add-Result 'release tag' 'warn' "tag $tag already exists on HEAD"
        }

        $script:versionName = $name
        $script:versionCode = [int]$code
        $script:releaseN = $releaseN
    }

    Invoke-Step 'identity' { Run-Script 'scripts/check-identity.ps1' @() }
    Invoke-Step 'feature map' { Run-Script 'scripts/check-feature-map.ps1' @() }
    Invoke-Step 'divergence' { Run-Script 'scripts/check-divergence.ps1' @('-Strict') }

    Invoke-Step 'privacy gate' {
        Run-Script 'scripts/privacy-gate.ps1' @()
        $privacyRange = '4b825dc642cb6eb9a060e54bf8d69288fbee4904..HEAD'
        if (@(& git rev-parse --verify HEAD~1 2>$null).Count -gt 0) {
            $privacyRange = 'HEAD~1..HEAD'
        }
        Run-Script 'scripts/privacy-gate.ps1' @('-Pushed', '-Range', $privacyRange, '-Strict')
    }

    if (Get-Command gitleaks -ErrorAction SilentlyContinue) {
        Invoke-Step 'gitleaks' {
            & gitleaks detect --source $Root --no-banner --redact 2>&1 | Write-Host
            if ($LASTEXITCODE -ne 0) { throw 'gitleaks reported findings' }
        }
    } else {
        Add-Result 'gitleaks' 'warn' 'gitleaks is not installed'
    }

    if ($Mirror) {
        Add-Result 'release signing' 'warn' 'mirror mode: signing check skipped'
    } else {
    Invoke-Step 'release signing' {
        $propertiesPath = if ($SigningProperties) { $SigningProperties } else { Join-Path $Root 'release.properties' }
        $values = Read-Properties $propertiesPath
        foreach ($key in @('RELEASE_STORE_FILE', 'RELEASE_STORE_PASSWORD', 'RELEASE_KEY_ALIAS', 'RELEASE_KEY_PASSWORD')) {
            $envValue = [Environment]::GetEnvironmentVariable($key)
            if ($envValue) { $values[$key] = $envValue }
        }
        foreach ($key in @('RELEASE_STORE_FILE', 'RELEASE_STORE_PASSWORD', 'RELEASE_KEY_ALIAS', 'RELEASE_KEY_PASSWORD')) {
            if (-not $values[$key]) { throw "missing $key (environment or release.properties)" }
        }
        $baseDir = if (Test-Path -LiteralPath $propertiesPath) { Split-Path -Parent (Resolve-Path -LiteralPath $propertiesPath).Path } else { $Root }
        $store = $values['RELEASE_STORE_FILE']
        if (-not [System.IO.Path]::IsPathRooted($store)) { $store = Join-Path $baseDir $store }
        if (-not (Test-Path -LiteralPath $store)) { throw "keystore not found: $store" }
        & (Join-Path $JavaHome 'bin/keytool.exe') -list -keystore $store -storepass $values['RELEASE_STORE_PASSWORD'] -alias $values['RELEASE_KEY_ALIAS'] 2>&1 | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'keystore cannot be opened with the supplied password/alias' }
    }
    }

    if ($SkipBuild -or $Mirror) {
        Add-Result 'release build' 'warn' $(if ($Mirror) { 'mirror mode: build skipped' } else { 'skipped (-SkipBuild)' })
    } else {
        Invoke-Step 'release build' {
            if (-not $script:versionName) { throw 'version stamp was not validated' }
            $gateDir = Join-Path $Root 'dist/.gate'
            if (Test-Path -LiteralPath $gateDir) { Remove-Item -LiteralPath $gateDir -Recurse -Force }
            $arguments = @(
                '-NoProfile', '-File', (Join-Path $Root 'scripts/build-apk.ps1'),
                '-Product', 'core', '-Abi', 'universal',
                '-OutDir', 'dist/.gate',
                '-JavaHome', $JavaHome, '-SdkRoot', $SdkRoot, '-GradleHome', $GradleHome
            )
            if ($SigningProperties) { $arguments += @('-SigningProperties', $SigningProperties) }
            & pwsh @arguments
            if ($LASTEXITCODE -ne 0) { throw 'release build failed' }
        }
    }

    if ($Full) {
        Invoke-Step 'full verification' {
            Write-Host '     running unit tests, lint and Local+ coverage (this is slow)...'
            & .\gradlew.bat ':app:verifyLocalPlusCoverage' ':app:lintAppCoreDebug' --no-configuration-cache --console=plain
            if ($LASTEXITCODE -ne 0) { throw 'unit tests, lint or coverage failed' }
        }
    } else {
        Add-Result 'full verification' 'warn' 'skipped (use -Full after upstream merges)'
    }
} finally {
    Pop-Location
}

$report = [pscustomobject]@{
    schema      = 1
    result      = if ($script:Failed) { 'fail' } else { 'pass' }
    generatedAtUtc = [DateTime]::UtcNow.ToString('o')
    versionName = $script:versionName
    releaseN    = $script:releaseN
    versionCode = $script:versionCode
    gitSha      = (& git -C $Root rev-parse HEAD).Trim()
    branch      = (& git -C $Root rev-parse --abbrev-ref HEAD).Trim()
    full        = [bool]$Full
    checks      = $script:Results
}
$json = $report | ConvertTo-Json -Depth 6
if ($JsonPath) {
    $target = if ([System.IO.Path]::IsPathRooted($JsonPath)) { $JsonPath } else { Join-Path $Root $JsonPath }
    $parent = Split-Path -Parent $target
    if ($parent -and -not (Test-Path -LiteralPath $parent)) { New-Item -ItemType Directory -Path $parent -Force | Out-Null }
    [System.IO.File]::WriteAllText($target, $json + "`n", (New-Object System.Text.UTF8Encoding($false)))
}

Write-Host ''
if ($script:Failed) {
    Write-Host 'release-gate: FAIL'
    exit 1
}
Write-Host "release-gate: clean ($($script:Results.Count) checks)"
exit 0
