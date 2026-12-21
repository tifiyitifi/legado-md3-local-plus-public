#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Report changed paths that are not registered in docs/upstream-divergence.md.
Default mode warns; -Strict fails for CI ratchets.
#>
param(
    [string]$Root = (Split-Path -Parent $PSScriptRoot),
    [switch]$Strict
)

$ErrorActionPreference = 'Stop'
$Root = [System.IO.Path]::GetFullPath($Root)
$doc = Get-Content -LiteralPath (Join-Path $Root 'docs/upstream-divergence.md') -Raw -Encoding UTF8
$missing = New-Object System.Collections.Generic.List[string]

Push-Location $Root
try {
    # Private clones track upstream/main. Public release clones only have the
    # release history (origin/main) or the previous squash parent (HEAD~1).
    $base = $null
    foreach ($candidate in @('upstream/main', 'origin/main', 'HEAD~1')) {
        & git rev-parse --verify --quiet "$candidate^{commit}" *> $null
        if ($LASTEXITCODE -eq 0) { $base = $candidate; break }
    }
    if (-not $base) { $base = '4b825dc642cb6eb9a060e54bf8d69288fbee4904' }
    $paths = @(& git diff --name-only $base --)
    $paths += @(& git ls-files --others --exclude-standard)
    $paths = $paths | Sort-Object -Unique
    $tick = [char]96
    foreach ($path in $paths) {
        $marker = $tick + $path + $tick
        if (-not $doc.Contains($marker)) { $missing.Add($path) | Out-Null }
    }
    if ($missing.Count -gt 0) {
        Write-Host "check-divergence: $($missing.Count) changed paths are not registered:"
        foreach ($path in $missing) { Write-Host "  $path" }
        if ($Strict) { exit 1 }
    } else { Write-Host 'check-divergence: all changed paths registered' }
    exit 0
} finally { Pop-Location }
