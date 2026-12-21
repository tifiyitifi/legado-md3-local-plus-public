#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
One-time mirror of the upstream remote into the EMPTY public repository.

Every pushed ref is an upstream ref with the exact upstream SHA: the script
never publishes a local branch, a local tag or a commit that upstream does not
already serve. It refuses to run once the public repository has any ref, so it
cannot overwrite the Local+ release line or tags on later runs.

The private pre-push hook only allows the private origin, so the mirror uses
`git push --no-verify` after this script has proved every source SHA belongs to
upstream. Do not copy that flag to an ordinary push.
#>
param(
    [string]$PublicRemote = 'public',
    [string]$UpstreamRemote = 'upstream',
    [int]$BatchSize = 30,
    [switch]$DryRun,
    [switch]$SkipDefaultBranch,
    [string]$Root = (Split-Path -Parent $PSScriptRoot)
)

$ErrorActionPreference = 'Stop'

function Fail([string]$message) {
    Write-Host "sync-upstream-public: FAIL: $message" -ForegroundColor Red
    exit 1
}

function Invoke-Git {
    param([string[]]$Arguments)
    & git @Arguments
    if ($LASTEXITCODE -ne 0) {
        Fail "git $($Arguments -join ' ') exited with $LASTEXITCODE"
    }
}

function Get-GitText {
    param([string[]]$Arguments)
    $output = & git @Arguments 2>$null
    if ($LASTEXITCODE -ne 0) {
        Fail "git $($Arguments -join ' ') exited with $LASTEXITCODE"
    }
    return @($output)
}

function Get-RemoteRefs([string]$Remote) {
    $map = [ordered]@{}
    foreach ($line in @(git ls-remote --heads --tags $Remote 2>$null)) {
        if ($LASTEXITCODE -ne 0) { Fail "git ls-remote $Remote failed" }
        if (-not $line) { continue }
        $parts = $line -split "`t", 2
        if ($parts.Count -ne 2) { continue }
        $sha = $parts[0]
        $ref = $parts[1]
        # Peeled annotated-tag lines are informational; the tag ref itself is
        # what gets mirrored.
        if ($ref.EndsWith('^{}')) { continue }
        $map[$ref] = $sha
    }
    return $map
}

Push-Location $Root
try {
    if (-not (& git remote get-url $PublicRemote 2>$null)) {
        Fail "remote '$PublicRemote' is not configured"
    }
    if (-not (& git remote get-url $UpstreamRemote 2>$null)) {
        Fail "remote '$UpstreamRemote' is not configured"
    }

    $publicRefs = Get-RemoteRefs $PublicRemote
    if ($publicRefs.Count -gt 0) {
        Fail "$PublicRemote is not empty ($($publicRefs.Count) refs); this script only seeds an empty repository"
    }

    Write-Host "fetching $UpstreamRemote..."
    Invoke-Git @('fetch', $UpstreamRemote, '--prune', '--no-tags',
        "+refs/heads/*:refs/remotes/$UpstreamRemote/*")
    Invoke-Git @('fetch', $UpstreamRemote, '--no-tags', '+refs/tags/*:refs/upstream-tags/*')

    $upstreamRefs = Get-RemoteRefs $UpstreamRemote
    if ($upstreamRefs.Count -eq 0) { Fail "$UpstreamRemote has no refs" }

    $branchSpecs = New-Object System.Collections.Generic.List[string]
    $tagSpecs = New-Object System.Collections.Generic.List[string]
    $branchNames = New-Object System.Collections.Generic.List[string]

    foreach ($ref in $upstreamRefs.Keys) {
        $sha = $upstreamRefs[$ref]
        if ($ref -like 'refs/heads/*') {
            $name = $ref.Substring('refs/heads/'.Length)
            $localRef = "refs/remotes/$UpstreamRemote/$name"
            $localSha = (Get-GitText @('rev-parse', '--verify', $localRef) | Select-Object -First 1)
            if (-not $localSha -or $localSha.Trim() -ne $sha) {
                Fail "$localRef does not match $UpstreamRemote/$name ($sha)"
            }
            $branchSpecs.Add("${localRef}:refs/heads/$name")
            $branchNames.Add($name)
        } elseif ($ref -like 'refs/tags/*') {
            $name = $ref.Substring('refs/tags/'.Length)
            $localRef = "refs/upstream-tags/$name"
            $localSha = (Get-GitText @('rev-parse', '--verify', $localRef) | Select-Object -First 1)
            if (-not $localSha -or $localSha.Trim() -ne $sha) {
                Fail "$localRef does not match $UpstreamRemote tag $name ($sha)"
            }
            $tagSpecs.Add("${localRef}:refs/tags/$name")
        }
    }

    Write-Host "mirroring $($branchSpecs.Count) branches and $($tagSpecs.Count) tags to $PublicRemote"

    $batches = @(
        @{ Label = 'branches'; Specs = $branchSpecs },
        @{ Label = 'tags'; Specs = $tagSpecs }
    )
    foreach ($batch in $batches) {
        $specs = @($batch.Specs)
        for ($offset = 0; $offset -lt $specs.Count; $offset += $BatchSize) {
            $chunk = $specs[$offset..([Math]::Min($offset + $BatchSize, $specs.Count) - 1)]
            if ($DryRun) {
                Write-Host "[dry-run] push $($batch.Label) $($chunk.Count): $($chunk[0]) ... $($chunk[-1])"
                continue
            }
            Invoke-Git (@('push', '--no-verify', $PublicRemote) + $chunk)
        }
    }

    if (-not $DryRun -and -not $SkipDefaultBranch -and $branchNames -contains 'main') {
        $url = (& git remote get-url $PublicRemote).Trim()
        if ($url -match 'github\.com[/:]([^/]+)/([^/]+?)(?:\.git)?/?$') {
            $slug = "$($Matches[1])/$($Matches[2])"
            & gh repo edit $slug --default-branch main 2>&1 | Out-Host
            if ($LASTEXITCODE -ne 0) {
                Write-Host "sync-upstream-public: WARN could not set the default branch on $slug" -ForegroundColor Yellow
            }
        }
    }

    if ($DryRun) {
        Write-Host 'sync-upstream-public: dry run complete'
        exit 0
    }

    Write-Host 'verifying the mirrored refs...'
    $mirrored = Get-RemoteRefs $PublicRemote
    foreach ($ref in $upstreamRefs.Keys) {
        if (-not $mirrored.Contains($ref)) { Fail "$PublicRemote is missing $ref" }
        if ($mirrored[$ref] -ne $upstreamRefs[$ref]) {
            Fail "$PublicRemote $ref is $($mirrored[$ref]), upstream is $($upstreamRefs[$ref])"
        }
    }
    foreach ($ref in $mirrored.Keys) {
        if (-not $upstreamRefs.Contains($ref)) { Fail "$PublicRemote has an unexpected ref $ref" }
    }

    Write-Host "sync-upstream-public: mirrored $($upstreamRefs.Count) upstream refs" -ForegroundColor Green
} finally {
    Pop-Location
}
