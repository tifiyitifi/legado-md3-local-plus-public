#!/usr/bin/env pwsh
#Requires -Version 5.1
<#
Verify that every local-shelf string in the default resources exists in all
supported Chinese locales. Missing translations fall back to the default
language, which is easy to miss because the UI still renders.
#>
param(
    [string]$Root = (Split-Path -Parent $PSScriptRoot)
)

$ErrorActionPreference = 'Stop'
$Root = [System.IO.Path]::GetFullPath($Root)
$prefix = 'localplus_local_shelf'

function Read-Strings([string]$Path) {
    [xml]$doc = Get-Content -Raw -Encoding UTF8 -LiteralPath $Path
    $map = @{}
    foreach ($entry in $doc.resources.string) {
        if ($entry.name -like "$prefix*") {
            $map[$entry.name] = [string]$entry.'#text'
        }
    }
    $map
}

function Get-Placeholders([string]$Text) {
    @([regex]::Matches($Text, '%\d+\$[a-zA-Z]') | ForEach-Object { $_.Value } | Sort-Object)
}

$defaultPath = Join-Path $Root 'app/src/main/res/values/strings.xml'
$baseStrings = Read-Strings $defaultPath
$baseKeys = @($baseStrings.Keys)
if ($baseKeys.Count -eq 0) {
    Write-Host "check-localplus-strings: no $prefix keys found"
    exit 1
}

$failed = $false
foreach ($locale in @('zh-rCN', 'zh-rTW', 'zh-rHK')) {
    $path = Join-Path $Root "app/src/main/res/values-$locale/strings.xml"
    $strings = Read-Strings $path
    $missing = @($baseKeys | Where-Object { -not $strings.ContainsKey($_) })
    if ($missing.Count -gt 0) {
        $failed = $true
        Write-Host "check-localplus-strings: $locale is missing $($missing.Count) keys"
        $missing | ForEach-Object { Write-Host "  $_" }
    }
    foreach ($key in $baseKeys) {
        if (-not $strings.ContainsKey($key)) { continue }
        $expected = Get-Placeholders $baseStrings[$key]
        $actual = Get-Placeholders $strings[$key]
        if (($expected -join ',') -ne ($actual -join ',')) {
            $failed = $true
            Write-Host "check-localplus-strings: $locale placeholder mismatch in $key"
        }
    }
}

if ($failed) { exit 1 }
Write-Host "check-localplus-strings: ok ($($baseKeys.Count) keys x 4 locales)"
