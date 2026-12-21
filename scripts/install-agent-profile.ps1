#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Install Local+ git hooks and scaffold the machine-specific privacy deny list.
The deny list is gitignored and must never be committed.
#>
param(
    [switch]$Remove,
    [switch]$Force
)

$ErrorActionPreference = 'Stop'
$root = [System.IO.Path]::GetFullPath((Split-Path -Parent $PSScriptRoot))

Push-Location $root
try {
    & git rev-parse --is-inside-work-tree > $null 2>&1
    if ($LASTEXITCODE -ne 0) { throw 'not a git work tree' }

    if ($Remove) {
        & git config --local --unset core.hooksPath 2>$null
        Write-Host 'Local+ hooks detached.'
        exit 0
    }

    $agents = Join-Path $root 'AGENTS.localplus.md'
    if (-not (Test-Path -LiteralPath $agents)) {
        throw 'AGENTS.localplus.md is missing; refusing to install an incomplete profile'
    }

    $hookDir = Join-Path $root '.githooks'
    foreach ($hook in @('pre-commit','commit-msg','pre-merge-commit','pre-push')) {
        if (-not (Test-Path -LiteralPath (Join-Path $hookDir $hook))) {
            throw "missing hook: .githooks/$hook"
        }
    }

    & git config --local core.hooksPath .githooks
    if ($LASTEXITCODE -ne 0) { throw 'failed to set core.hooksPath' }

    $denyDir = Join-Path $root '.localprivacy'
    $denyFile = Join-Path $denyDir 'deny-list.txt'
    $example = Join-Path $PSScriptRoot 'privacy-gate-deny-list.example.txt'
    if (-not (Test-Path -LiteralPath $denyDir)) {
        New-Item -ItemType Directory -Path $denyDir -Force | Out-Null
    }
    if (-not (Test-Path -LiteralPath $denyFile)) {
        if (Test-Path -LiteralPath $example) {
            Copy-Item -LiteralPath $example -Destination $denyFile
        } else {
            New-Item -ItemType File -Path $denyFile | Out-Null
        }
    }

    $existing = @(Get-Content -LiteralPath $denyFile -Encoding UTF8 |
        ForEach-Object { $_.Trim() } |
        Where-Object { $_ -ne '' -and -not $_.StartsWith('#') })

    function Add-Term([string]$term) {
        if ([string]::IsNullOrWhiteSpace($term) -or $term.Length -lt 3) { return }
        if ($term -eq 'legado-md3-local-plus-private') { return }
        foreach ($line in $script:existing) {
            if ([string]::Equals($line, $term, [StringComparison]::OrdinalIgnoreCase)) { return }
        }
        Add-Content -LiteralPath $denyFile -Value $term -Encoding UTF8
        $script:existing += $term
        $script:added++
    }
    $script:existing = $existing
    $script:added = 0

    Add-Term $env:USERNAME
    Add-Term $env:COMPUTERNAME
    Add-Term (& git config --local user.name 2>$null)
    Add-Term (& git config --local user.email 2>$null)
    Add-Term (& git config --global user.name 2>$null)
    Add-Term (& git config --global user.email 2>$null)

    if (Get-Command gh -ErrorAction SilentlyContinue) {
        try { Add-Term (& gh api user --jq '.login' 2>$null) } catch { }
    }

    & git config --local core.hooksPath .githooks > $null
    Write-Host "Local+ profile installed. Deny terms added: $script:added"
    Write-Host 'Deny list: .localprivacy/deny-list.txt (gitignored; never commit)'
    exit 0
} catch {
    Write-Host "Local+ profile install failed: $($_.Exception.Message)"
    exit 1
} finally {
    Pop-Location
}
