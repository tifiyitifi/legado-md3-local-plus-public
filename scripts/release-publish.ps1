#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Publish a Local+ release through the squash release branches:

  localplus/dev1 -> squash-only (private backup) -> squash-release (same commit)
                 -> public main (fast-forward) + public squash-release (CI trigger)

The squash commit has the current tree of the dev branch and its parent is the
current public main tip, so the public push is a fast-forward and CI scans only
the release delta. Nothing is pushed before local preflight checks pass.
#>
param(
    [string]$DevBranch = 'localplus/dev1',
    [string]$PublicRemote = 'public',
    [string]$PublicBranch = 'main',
    [string]$TriggerBranch = 'squash-release',
    [string]$SquashBackupRemote = 'origin',
    [string]$SquashBackupBranch = 'squash-only',
    [int]$WatchTimeoutMinutes = 90,
    [switch]$DryRun,
    [switch]$NoPush,
    [switch]$SkipChecks,
    [switch]$Watch,
    [string]$Root = (Split-Path -Parent $PSScriptRoot)
)

$ErrorActionPreference = 'Stop'
$Root = [System.IO.Path]::GetFullPath($Root)

function Fail([string]$message) {
    Write-Host "release-publish: FAIL: $message" -ForegroundColor Red
    exit 1
}

function Invoke-Git {
    & git -C $Root @args
    if ($LASTEXITCODE -ne 0) { Fail "git $($args -join ' ') exited with $LASTEXITCODE" }
}

function Get-GitText {
    $output = & git -C $Root @args
    if ($LASTEXITCODE -ne 0) { Fail "git $($args -join ' ') exited with $LASTEXITCODE" }
    return ($output -join "`n").Trim()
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

function Get-RepoPath([string]$Url) {
    if ($Url -match '^https://github\.com/([^/]+)/([^/]+?)(?:\.git)?/?$') { return "$($Matches[1])/$($Matches[2])" }
    if ($Url -match '^git@github\.com:([^/]+)/([^/]+?)(?:\.git)?$') { return "$($Matches[1])/$($Matches[2])" }
    if ($Url -match '^ssh://git@github\.com/([^/]+)/([^/]+?)(?:\.git)?/?$') { return "$($Matches[1])/$($Matches[2])" }
    return $null
}

Push-Location $Root
try {
    if (-not (Test-Path -LiteralPath (Join-Path $Root 'localplus-version.properties'))) {
        Fail 'localplus-version.properties is missing'
    }
    $stamp = Read-Properties (Join-Path $Root 'localplus-version.properties')
    $versionName = $stamp['VERSION_NAME']
    if (-not $versionName) { Fail 'VERSION_NAME is missing from localplus-version.properties' }
    $notes = Join-Path $Root "docs/releases/$versionName.md"
    if (-not (Test-Path -LiteralPath $notes)) { Fail "missing release notes: docs/releases/$versionName.md" }

    $branch = Get-GitText @('rev-parse', '--abbrev-ref', 'HEAD')
    if ($branch -ne $DevBranch) { Fail "current branch is $branch; expected $DevBranch" }
    $status = @(& git -C $Root status --porcelain --untracked-files=normal)
    if ($LASTEXITCODE -ne 0) { Fail 'git status failed' }
    if ($status.Count -gt 0) { Fail 'working tree is dirty' }

    $publicUrl = Get-GitText @('remote', 'get-url', '--push', $PublicRemote)
    $repoPath = Get-RepoPath $publicUrl
    if (-not $repoPath) { Fail "$PublicRemote is not a recognized GitHub remote" }

    Invoke-Git @('fetch', '-q', $PublicRemote, "+refs/heads/${PublicBranch}:refs/remotes/$PublicRemote/$PublicBranch")
    $publicTip = Get-GitText @('rev-parse', "--verify", "$PublicRemote/$PublicBranch^{commit}")
    $devTip = Get-GitText @('rev-parse', "$DevBranch^{commit}")
    if ($devTip.Length -ne 40) { Fail 'could not resolve dev branch commit' }

    $tag = "v$versionName"
    $remoteTag = (& git -C $Root ls-remote --tags $PublicRemote "refs/tags/$tag" 2>$null)
    if ($LASTEXITCODE -ne 0) { Fail "could not check public tags for $tag" }
    if ($remoteTag) { Fail "tag $tag already exists on $PublicRemote; release a new version instead" }

    if (-not $SkipChecks) {
        Write-Host 'release-publish: running privacy gate self-test'
        & pwsh -NoProfile -File (Join-Path $Root 'scripts/privacy-gate-selftest.ps1')
        if ($LASTEXITCODE -ne 0) { Fail 'privacy-gate self-test failed' }
    }

    if ($DryRun) {
        Write-Host "release-publish: dry run"
        Write-Host "  version=$versionName tag=$tag"
        Write-Host "  tree=$DevBranch ($devTip)"
        Write-Host "  parent=$PublicRemote/$PublicBranch ($publicTip)"
        Write-Host "  locals: $SquashBackupBranch, $TriggerBranch"
        Write-Host "  pushes: $SquashBackupRemote $SquashBackupBranch; $PublicRemote ${TriggerBranch}:$PublicBranch and ${TriggerBranch}:$TriggerBranch"
        exit 0
    }

    $tree = Get-GitText @('rev-parse', "$DevBranch^{tree}")
    $message = "release: $versionName"
    $squash = (& git -C $Root commit-tree $tree -p $publicTip -m $message)
    if ($LASTEXITCODE -ne 0) { Fail 'git commit-tree failed' }
    $squash = ($squash -join "`n").Trim()
    if ($squash -notmatch '^[0-9a-f]{40}$') { Fail 'invalid squash commit SHA' }

    if (-not $SkipChecks) {
        Write-Host 'release-publish: running strict privacy scan on the squash release commit'
        & pwsh -NoProfile -File (Join-Path $Root 'scripts/privacy-gate.ps1') -Pushed -Range "$publicTip..$squash" -Strict
        if ($LASTEXITCODE -ne 0) { Fail 'privacy gate rejected the squash release commit' }
    }

    Invoke-Git @('branch', '-f', $SquashBackupBranch, $squash)
    Invoke-Git @('branch', '-f', $TriggerBranch, $squash)
    & git -C $Root diff --quiet $TriggerBranch $DevBranch --
    if ($LASTEXITCODE -ne 0) { Fail 'squash tree differs from dev branch' }
    $squashParent = Get-GitText @('rev-parse', "$TriggerBranch^")
    if ($squashParent -ne $publicTip) { Fail 'squash parent is not the public main tip' }
    $distance = Get-GitText @('rev-list', '--count', "$publicTip..$TriggerBranch")
    if ($distance -ne '1') { Fail "expected one squash commit, got $distance" }

    Write-Host "release-publish: squash commit $squash (parent $publicTip)"
    Write-Host "release-publish: pushing $SquashBackupRemote/$SquashBackupBranch backup"
    Invoke-Git @('push', $SquashBackupRemote, "${SquashBackupBranch}:refs/heads/$SquashBackupBranch")

    if ($NoPush) {
        Write-Host 'release-publish: -NoPush set; public push skipped'
        exit 0
    }

    Write-Host "release-publish: pushing $PublicRemote $PublicBranch and $TriggerBranch"
    Invoke-Git @('push', $PublicRemote, "${TriggerBranch}:refs/heads/$PublicBranch")
    Invoke-Git @('push', $PublicRemote, "${TriggerBranch}:refs/heads/$TriggerBranch")

    if ($Watch) {
        Write-Host "release-publish: waiting for public workflow $versionName"
        $started = Get-Date
        $deadline = $started.AddMinutes($WatchTimeoutMinutes)
        $run = $null
        while ((Get-Date) -lt $deadline) {
            $raw = (& gh run list --repo $repoPath --workflow localplus-release.yml --branch $TriggerBranch --limit 10 --json databaseId,status,conclusion,headSha,url,createdAt 2>$null)
            if ($LASTEXITCODE -eq 0 -and $raw) {
                try {
                    $runs = @($raw | ConvertFrom-Json)
                    $run = $runs | Where-Object { $_.headSha -eq $squash } | Select-Object -First 1
                } catch { $run = $null }
            }
            if ($run -and $run.status -eq 'completed') { break }
            Start-Sleep -Seconds 15
        }
        if (-not $run) { Fail 'timed out waiting for the public release workflow' }
        if ($run.conclusion -ne 'success') {
            Write-Host "release-publish: public workflow failed: $($run.url)" -ForegroundColor Red
            exit 1
        }
        $releaseRaw = (& gh release view $tag --repo $repoPath --json tagName,isDraft,isPrerelease,assets,url 2>$null)
        if ($LASTEXITCODE -ne 0 -or -not $releaseRaw) { Fail "release $tag was not created" }
        $release = $releaseRaw | ConvertFrom-Json
        $assets = @($release.assets | ForEach-Object { $_.name })
        $required = @(
            'SHA256SUMS.txt',
            'release-manifest.json',
            'appCoreRelease-mapping.txt',
            'appComicRelease-mapping.txt'
        )
        foreach ($product in @('core', 'comic')) {
            foreach ($abi in @('arm64-v8a', 'armeabi-v7a', 'universal')) {
                $required += "legado-md3-local-plus_${versionName}_${product}_${abi}_release.apk"
            }
        }
        $missing = @($required | Where-Object { $_ -notin $assets })
        if ($missing.Count -gt 0) { Fail ("release $tag is missing assets: " + ($missing -join ', ')) }
        Write-Host "release-publish: released $tag ($($release.url)) with $($assets.Count) assets"
    }
    exit 0
} finally {
    Pop-Location
}
