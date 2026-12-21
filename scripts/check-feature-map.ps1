#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Validate Gherkin coverage tags and their test/script targets.
Exit 0 valid, 1 missing or invented coverage.
#>
param([string]$Root = (Split-Path -Parent $PSScriptRoot))

$ErrorActionPreference = 'Stop'
$Root = [System.IO.Path]::GetFullPath($Root)
$failures = New-Object System.Collections.Generic.List[string]

Push-Location $Root
try {
    $map = Get-Content -LiteralPath 'features/README.md' -Raw -Encoding UTF8
    $features = Get-ChildItem -LiteralPath 'features' -Filter '*.feature' -File
    if ($features.Count -eq 0) { throw 'no .feature files found' }

    foreach ($feature in $features) {
        $lines = Get-Content -LiteralPath $feature.FullName -Encoding UTF8
        $scenario = ''
        foreach ($line in $lines) {
            if ($line -match '^\s*Scenario:\s*(.+)$') { $scenario = $Matches[1].Trim(); continue }
            if ($line -notmatch '^\s*(@.+)$') { continue }
            $tags = $Matches[1] -split '\s+'
            $hasEvidence = $false
            foreach ($tag in $tags) {
                if ($tag -eq '@manual') { $hasEvidence = $true; continue }
                if ($tag -match '^@script:(.+)$') {
                    $path = $Matches[1]
                    if (Test-Path -LiteralPath $path) { $hasEvidence = $true }
                    else { $script:failures.Add("$($feature.Name): missing script $path") | Out-Null }
                }
                if ($tag -match '^@unit:([A-Za-z0-9_.]+)$') {
                    $class = ($Matches[1] -split '\.')[-1]
                    $matches = @(Get-ChildItem -LiteralPath 'app/src/test' -Recurse -Filter "$class.kt" -File -ErrorAction SilentlyContinue)
                    if ($matches.Count -gt 0) { $hasEvidence = $true }
                    else { $script:failures.Add("$($feature.Name): missing unit test $class") | Out-Null }
                }
            }
            if (-not $hasEvidence) { $script:failures.Add("$($feature.Name): scenario '$scenario' has no evidence tag") | Out-Null }
            if ($scenario -and -not $map.Contains($scenario)) {
                $script:failures.Add("$($feature.Name): scenario '$scenario' missing from features/README.md") | Out-Null
            }
        }
    }

    if ($failures.Count -gt 0) {
        Write-Host "check-feature-map: FAIL ($($failures.Count))"
        foreach ($failure in $failures) { Write-Host "  $failure" }
        exit 1
    }
    Write-Host 'check-feature-map: clean'
    exit 0
} finally { Pop-Location }
